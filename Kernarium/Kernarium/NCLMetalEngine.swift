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
    private let textured: MTLRenderPipelineState
    private let depthState: MTLDepthStencilState
    private let noDepthState: MTLDepthStencilState
    private var depthTarget: MTLTexture?
    private var cached: NCLScene?
    private var gl: NCLGLRenderer?
    var cacheHits: (Int,Int) { (gl?.textureHits ?? 0, gl?.meshHits ?? 0) }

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
    struct MeshOut { float4 position [[position]]; float2 uv; };
    vertex MeshOut meshVertex(uint id [[vertex_id]], const device float *v [[buffer(0)]],
                              constant float4 &frame [[buffer(1)]]) {
        uint i = 5 * id;
        float2 p = float2(v[i], v[i+1]);
        float2 q = float2(frame.x*p.x - frame.y*p.y, frame.y*p.x + frame.x*p.y);
        MeshOut result;
        result.position = float4(q * frame.zw, v[i+2], 1);
        result.uv = float2(v[i+3], v[i+4]);
        return result;
    }
    fragment float4 meshFragment(MeshOut in [[stage_in]], texture2d<float> atlas [[texture(0)]]) {
        constexpr sampler point(coord::normalized, address::clamp_to_edge, filter::nearest);
        return atlas.sample(point, in.uv);
    }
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
        descriptor.label = "NCL • Indexed RGBA + depth"
        descriptor.vertexFunction = library.makeFunction(name: "meshVertex")
        descriptor.fragmentFunction = library.makeFunction(name: "meshFragment")
        descriptor.depthAttachmentPixelFormat = .depth32Float
        textured = try device.makeRenderPipelineState(descriptor: descriptor)
        let depth = MTLDepthStencilDescriptor()
        depth.depthCompareFunction = .less
        depth.isDepthWriteEnabled = true
        guard let state = device.makeDepthStencilState(descriptor: depth) else {
            throw Failure.unavailable("Depth state unavailable")
        }
        depthState = state
        // Keep the depth attachment and provide a complete state on every draw.
        let disabled = MTLDepthStencilDescriptor()
        disabled.depthCompareFunction = .always
        disabled.isDepthWriteEnabled = false
        guard let bypass = device.makeDepthStencilState(descriptor: disabled) else {
            throw Failure.unavailable("Cannot create depth bypass state")
        }
        noDepthState = bypass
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

    func encode(target: MTLTexture, angle: Float, scene: Data? = nil,
                depthEnabled: Bool = true) throws -> MTLCommandBuffer {
        guard target.pixelFormat == Self.format, target.sampleCount == 1,
              let command = queue.makeCommandBuffer() else { throw Failure.unavailable("Invalid Metal target") }
        if let scene, scene.count != 448 {
            if gl == nil { gl = try NCLGLRenderer(device: device) }
            guard let gl else { throw Failure.unavailable("GL pipeline") }
            try gl.encode(scene, target: target, command: command)
            return command
        }
        let pass = MTLRenderPassDescriptor()
        let color = pass.colorAttachments[0]!
        color.texture = target
        color.loadAction = .clear
        color.storeAction = .store
        color.clearColor = MTLClearColorMake(0.025, 0.045, 0.085, 1)
        if let scene {
            if cached?.bytes != scene { cached = try NCLScene(device: device, data: scene) }
            if depthTarget?.width != target.width || depthTarget?.height != target.height {
                let desc = MTLTextureDescriptor.texture2DDescriptor(
                    pixelFormat: .depth32Float, width: target.width, height: target.height, mipmapped: false)
                desc.usage = .renderTarget
                desc.storageMode = .private
                depthTarget = device.makeTexture(descriptor: desc)
            }
            guard let depthTarget else { throw Failure.unavailable("Depth allocation failed") }
            pass.depthAttachment.texture = depthTarget
            pass.depthAttachment.clearDepth = 1
            pass.depthAttachment.loadAction = .clear
            pass.depthAttachment.storeAction = .dontCare
        }
        guard let encoder = command.makeRenderCommandEncoder(descriptor: pass) else {
            throw Failure.unavailable("Cannot create Metal render encoder")
        }
        let width = Float(target.width), height = Float(target.height)
        let side = min(width, height)
        var frame = SIMD4<Float>(cos(angle), sin(angle), side / width, side / height)
        encoder.setVertexBytes(&frame, length: MemoryLayout<SIMD4<Float>>.stride, index: 1)
        if scene != nil, let mesh = cached {
            encoder.setRenderPipelineState(textured)
            encoder.setDepthStencilState(depthEnabled ? depthState : noDepthState)
            encoder.setVertexBuffer(mesh.vertex, offset: 0, index: 0)
            encoder.setFragmentTexture(mesh.texture, index: 0)
            for offset in [0, 12] {
                encoder.drawIndexedPrimitives(type: .triangle, indexCount: 6, indexType: .uint16,
                                              indexBuffer: mesh.index, indexBufferOffset: offset)
            }
        } else {
            encoder.setRenderPipelineState(pipeline)
            encoder.setVertexBuffer(vertices, offset: 0, index: 0)
            encoder.drawPrimitives(type: .triangle, vertexStart: 0, vertexCount: 3)
        }
        encoder.endEncoding()
        return command
    }

    /// One diagnostic frame only. Never wait for GPU completion in the display loop.
    func checkPixels(scene: Data? = nil, depthEnabled: Bool = true, direct: Bool = false) throws {
        let desc = MTLTextureDescriptor.texture2DDescriptor(
            pixelFormat: Self.format, width: 128, height: 128, mipmapped: false)
        desc.storageMode = .private
        desc.usage = .renderTarget
        guard let texture = device.makeTexture(descriptor: desc) else {
            throw Failure.unavailable("Cannot allocate test texture")
        }
        let command = try encode(target: texture, angle: 0, scene: scene, depthEnabled: depthEnabled)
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
            let phase = scene == nil ? "RGB" : "mesh depth=\(depthEnabled)"
            throw Failure.unavailable("\(phase): \(command.error?.localizedDescription ?? "GPU test failed")")
        }
        func sample(_ x: Int, _ y: Int) -> SIMD4<UInt8> {
            staging.contents().load(fromByteOffset: y * stride + x * 4, as: SIMD4<UInt8>.self)
        }
        let bg = sample(3, 3), center = sample(64, 64)
        if direct {
            guard center == SIMD4<UInt8>(0,0,255,255), bg == center else {
                throw Failure.unavailable("Direct depth, texture reference or alpha cutout failed")
            }
            return
        }
        if let scene, scene.count > 4032 {
            guard sample(64,16) == SIMD4<UInt8>(255,0,0,255),
                  sample(64,112) == SIMD4<UInt8>(0,0,255,255) else {
                throw Failure.unavailable("Incorrect framebuffer orientation or color")
            }
            return
        }
        if scene?.count == 4032 {
            // Expected RGBA from the same OpenGL calls in native-metal/GLCheck.c.
            let samples: [(Int, Int, SIMD4<UInt8>)] = [
                (3,3,[10,20,31,255]), (32,32,[0,0,255,255]), (64,32,[255,255,0,255]),
                (32,64,[255,0,0,255]), (74,70,[0,255,0,255]), (94,94,[180,40,210,255]),
                (64,64,[128,255,128,191])
            ]
            for (x,y,expected) in samples {
                let b = sample(x,y)
                let rgba = SIMD4<UInt8>(b.z,b.y,b.x,b.w)
                for lane in 0..<4 where abs(Int(rgba[lane]) - Int(expected[lane])) > 1 {
                    throw Failure.unavailable("GL pixel (\(x),\(y)) got \(rgba), expected \(expected)")
                }
            }
            return
        }
        if scene != nil {
            let mint = SIMD4<UInt8>(200, 229, 42, 255)
            let gold = SIMD4<UInt8>(54, 207, 250, 255)
            let purple = SIMD4<UInt8>(173, 71, 152, 255)
            guard bg.w == 255, bg.z < 12, sample(20, 28) == mint,
                  sample(40, 28) == gold, sample(100, 91) == purple,
                  center == (depthEnabled ? gold : purple) else {
                throw Failure.unavailable("Depth=\(depthEnabled) BGRA: \(sample(20,28)) \(sample(40,28)) \(sample(100,91)) \(center)")
            }
            return
        }
        let top = sample(64, 28), left = sample(34, 81), right = sample(94, 81)
        guard bg.x < 30, bg.y < 20, bg.z < 12, bg.w == 255,
              center.x > 90, center.y > 90, center.z > 80, center.w == 255,
              top.z > 180, left.y > 180, right.x > 180 else {
            throw Failure.unavailable("Unexpected BGRA samples: \(bg) \(center) \(top) \(left) \(right)")
        }
    }
}
