// SPDX-License-Identifier: GPL-2.0-or-later
import Foundation
import Metal

/// Native host pipeline. Both the drawable and the readback test use encode().
final class NCLMetalEngine {
    enum Failure: LocalizedError {
        case unavailable(String)
        var errorDescription: String? {
            switch self { case .unavailable(let reason): return reason }
        }
    }

    static let format: MTLPixelFormat = .bgra8Unorm
    let device: MTLDevice
    let queue: MTLCommandQueue
    private let pipeline: MTLRenderPipelineState
    private let vertices: MTLBuffer

    // Two float4 lanes per vertex. Keep the host and MSL strides identical.
    private static let source = """
    #include <metal_stdlib>
    using namespace metal;
    struct Vertex { float4 position; float4 color; };
    struct Raster { float4 position [[position]]; float4 color; };
    vertex Raster nclVertex(uint id [[vertex_id]], const device Vertex *v [[buffer(0)]],
                            constant float4 &frame [[buffer(1)]]) {
        float2 p = v[id].position.xy;
        float2 q = float2(frame.x*p.x - frame.y*p.y, frame.y*p.x + frame.x*p.y);
        Raster result;
        result.position = float4(q * frame.zw, 0.0, 1.0);
        result.color = v[id].color;
        return result;
    }
    fragment float4 nclFragment(Raster in [[stage_in]]) { return in.color; }
    """

    init(device: MTLDevice) throws {
        self.device = device
        guard let queue = device.makeCommandQueue() else { throw Failure.unavailable("Metal queue unavailable") }
        self.queue = queue
        let library = try device.makeLibrary(source: Self.source, options: nil)
        let descriptor = MTLRenderPipelineDescriptor()
        descriptor.label = "NCL • Vertex colors"
        descriptor.vertexFunction = library.makeFunction(name: "nclVertex")
        descriptor.fragmentFunction = library.makeFunction(name: "nclFragment")
        descriptor.colorAttachments[0].pixelFormat = Self.format
        pipeline = try device.makeRenderPipelineState(descriptor: descriptor)
        let data: [SIMD4<Float>] = [
            [0, 0.78, 0, 1], [1, 0.24, 0.16, 1],
            [-0.6755, -0.39, 0, 1], [0.10, 1, 0.57, 1],
            [0.6755, -0.39, 0, 1], [0.20, 0.40, 1, 1],
        ]
        guard let buffer = data.withUnsafeBytes({ bytes in
            device.makeBuffer(bytes: bytes.baseAddress!, length: bytes.count, options: .storageModeShared)
        }) else { throw Failure.unavailable("Vertex allocation failed") }
        vertices = buffer
    }

    func encode(target: MTLTexture, angle: Float) throws -> MTLCommandBuffer {
        guard target.pixelFormat == Self.format, target.sampleCount == 1,
              let command = queue.makeCommandBuffer() else { throw Failure.unavailable("Invalid Metal target") }
        let pass = MTLRenderPassDescriptor()
        let color = pass.colorAttachments[0]!
        color.texture = target
        color.loadAction = .clear
        color.storeAction = .store
        color.clearColor = MTLClearColorMake(0.025, 0.045, 0.085, 1)
        guard let encoder = command.makeRenderCommandEncoder(descriptor: pass) else {
            throw Failure.unavailable("Cannot create Metal render encoder")
        }
        let width = Float(target.width), height = Float(target.height)
        let side = min(width, height)
        var frame = SIMD4<Float>(cos(angle), sin(angle), side / width, side / height)
        encoder.setRenderPipelineState(pipeline)
        encoder.setVertexBuffer(vertices, offset: 0, index: 0)
        encoder.setVertexBytes(&frame, length: MemoryLayout<SIMD4<Float>>.stride, index: 1)
        encoder.drawPrimitives(type: .triangle, vertexStart: 0, vertexCount: 3)
        encoder.endEncoding()
        return command
    }

    /// One diagnostic frame only. Never wait for GPU completion in the display loop.
    func checkPixels() throws {
        let desc = MTLTextureDescriptor.texture2DDescriptor(
            pixelFormat: Self.format, width: 128, height: 128, mipmapped: false)
        desc.storageMode = .private
        desc.usage = .renderTarget
        guard let texture = device.makeTexture(descriptor: desc) else {
            throw Failure.unavailable("Cannot allocate test texture")
        }
        let command = try encode(target: texture, angle: 0)
        // Explicit GPU copy avoids CPU texture coherence differences on Intel Macs.
        let stride = 128 * 4
        guard let staging = device.makeBuffer(length: stride * 128, options: .storageModeShared),
              let blit = command.makeBlitCommandEncoder() else {
            throw Failure.unavailable("Cannot allocate readback resources")
        }
        blit.copy(from: texture, sourceSlice: 0, sourceLevel: 0,
                  sourceOrigin: MTLOrigin(x: 0, y: 0, z: 0),
                  sourceSize: MTLSize(width: 128, height: 128, depth: 1),
                  to: staging, destinationOffset: 0, destinationBytesPerRow: stride,
                  destinationBytesPerImage: stride * 128)
        blit.endEncoding()
        command.commit()
        command.waitUntilCompleted()
        guard command.status == .completed else {
            throw Failure.unavailable(command.error?.localizedDescription ?? "GPU test failed")
        }
        func sample(_ x: Int, _ y: Int) -> SIMD4<UInt8> {
            staging.contents().load(fromByteOffset: y * stride + x * 4, as: SIMD4<UInt8>.self)
        }
        let bg = sample(3, 3), center = sample(64, 64)
        let top = sample(64, 28), left = sample(34, 81), right = sample(94, 81)
        guard bg.x < 30, bg.y < 20, bg.z < 12, bg.w == 255,
              center.x > 90, center.y > 90, center.z > 80, center.w == 255,
              top.z > 180, left.y > 180, right.x > 180 else {
            throw Failure.unavailable("Unexpected BGRA samples: \(bg) \(center) \(top) \(left) \(right)")
        }
    }
}
