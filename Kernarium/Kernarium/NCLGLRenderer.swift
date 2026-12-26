// SPDX-License-Identifier: GPL-2.0-or-later
import Foundation
import Metal

/// V3 contains a bounded list of independent GL draw snapshots.
final class NCLGLRenderer {
    private let device: MTLDevice
    private let solid: MTLRenderPipelineState
    private let blended: MTLRenderPipelineState
    private var states: [Int: MTLDepthStencilState] = [:]
    private var depth: MTLTexture?
    // Immutable resources. Keys include every byte, so animated textures and
    // changed vertices cannot alias. Metal retains submitted resources on eviction.
    private final class Cache<Resource> {
        private var entries: [Data: (Resource, Int, Int)] = [:]
        private var bytes = 0
        private var clock = 0
        private let budget: Int
        init(_ budget: Int) { self.budget = budget }
        func get(_ key: Data) -> Resource? {
            guard let item = entries[key] else { return nil }
            clock += 1
            entries[key] = (item.0, item.1, clock)
            return item.0
        }
        func add(_ key: Data, _ value: Resource, _ allocation: Int) {
            let size = allocation + key.count
            guard size <= budget else { return }
            while bytes + size > budget || entries.count >= 256 {
                guard let oldest = entries.min(by: { $0.value.2 < $1.value.2 }) else { break }
                bytes -= oldest.value.1
                entries.removeValue(forKey: oldest.key)
            }
            clock += 1
            entries[key] = (value, size, clock)
            bytes += size
        }
    }
    private let textures = Cache<MTLTexture>(36 << 20)
    private let meshes = Cache<MTLBuffer>(12 << 20)
    private(set) var textureHits = 0
    private(set) var meshHits = 0

    private static let shader = """
    #include <metal_stdlib>
    using namespace metal;
    struct Out { float4 pos [[position]]; float2 uv; float4 color; };
    struct Transform { float4x4 model; float4x4 projection; };
    vertex Out glVertex(uint id [[vertex_id]], device const float *v [[buffer(0)]],
                        constant Transform &m [[buffer(1)]]) {
        uint i = id * 10;
        Out o;
        float4 p = float4(v[i], v[i+1], v[i+2], v[i+3]);
        o.pos = m.projection * (m.model * p);
        o.pos.z = (o.pos.z + o.pos.w) * 0.5;
        o.uv = float2(v[i+4],v[i+5]);
        o.color = float4(v[i+6],v[i+7],v[i+8],v[i+9]);
        return o;
    }
    fragment float4 glFragment(Out in [[stage_in]], texture2d<float> image [[texture(0)]],
                               constant uint &state [[buffer(0)]]) {
        constexpr sampler point(coord::normalized, address::clamp_to_edge, filter::nearest);
        constexpr sampler smoothSample(coord::normalized, address::clamp_to_edge, filter::linear);
        float2 uv = in.uv;
        if (state & 1024u) uv.x = fract(uv.x);
        if (state & 2048u) uv.y = fract(uv.y);
        float4 result = ((state & 512u) ? image.sample(smoothSample, uv) : image.sample(point, uv)) * in.color;
        if (state & 4096u) {
            float ref = float((state >> 13) & 255u) / 255.0;
            float a = result.a;
            uint op = (state >> 21) & 7u;
            bool pass = op == 7u || (op == 1u && a < ref) || (op == 2u && a == ref)
                || (op == 3u && a <= ref) || (op == 4u && a > ref)
                || (op == 5u && a != ref) || (op == 6u && a >= ref);
            if (!pass) discard_fragment();
        } else if ((state & 8u) && result.a <= 0.1) discard_fragment();
        return result;
    }
    """

    init(device: MTLDevice) throws {
        self.device = device
        let lib = try device.makeLibrary(source: Self.shader, options: nil)
        let desc = MTLRenderPipelineDescriptor()
        desc.vertexFunction = lib.makeFunction(name: "glVertex")
        desc.fragmentFunction = lib.makeFunction(name: "glFragment")
        desc.depthAttachmentPixelFormat = .depth32Float
        let color = desc.colorAttachments[0]!
        color.pixelFormat = NCLMetalEngine.format
        solid = try device.makeRenderPipelineState(descriptor: desc)
        color.isBlendingEnabled = true
        color.sourceRGBBlendFactor = .sourceAlpha
        color.destinationRGBBlendFactor = .oneMinusSourceAlpha
        color.sourceAlphaBlendFactor = .sourceAlpha
        color.destinationAlphaBlendFactor = .oneMinusSourceAlpha
        blended = try device.makeRenderPipelineState(descriptor: desc)
    }

    private func depthState(_ flags: Int) throws -> MTLDepthStencilState {
        let key = flags & 0x73
        if let state = states[key] { return state }
        let descriptor = MTLDepthStencilDescriptor()
        let functions: [MTLCompareFunction] = [.never,.less,.equal,.lessEqual,.greater,.notEqual,.greaterEqual,.always]
        descriptor.depthCompareFunction = flags & 1 == 0 ? .always : functions[((flags >> 4) & 7) ^ 1]
        descriptor.isDepthWriteEnabled = flags & 3 == 3
        guard let result = device.makeDepthStencilState(descriptor: descriptor) else {
            throw NCLMetalEngine.Failure.unavailable("GL depth state")
        }
        states[key] = result
        return result
    }

    private func texture(_ data: Data, width: Int, height: Int, cache: Bool) throws -> MTLTexture {
        if cache, let cached = textures.get(data) { textureHits += 1; return cached }
        let desc = MTLTextureDescriptor.texture2DDescriptor(
            pixelFormat: .rgba8Unorm, width: width, height: height, mipmapped: false)
        desc.usage = .shaderRead
        guard let result = device.makeTexture(descriptor: desc) else {
            throw NCLMetalEngine.Failure.unavailable("GL texture")
        }
        data.withUnsafeBytes { raw in
            result.replace(region: MTLRegionMake2D(0, 0, width, height), mipmapLevel: 0,
                           withBytes: raw.baseAddress! + 8, bytesPerRow: width * 4)
        }
        if cache { textures.add(data, result, result.allocatedSize) }
        return result
    }

    func encode(_ data: Data, target: MTLTexture, command: MTLCommandBuffer) throws {
        let invalid = NCLMetalEngine.Failure.unavailable("Malformed GL frame")
        guard data.count >= 16, data.count % 4 == 0, data.count <= 16781248 else { throw invalid }
        try data.withUnsafeBytes { raw in
            func word(_ i: Int) -> Int { Int(raw.loadUnaligned(fromByteOffset: i * 4, as: UInt32.self)) }
            let end = word(0), clear = word(1), draws = word(2)
            let direct = word(3) != 0
            var images: [MTLTexture] = []
            guard (4...(data.count / 4)).contains(end), draws <= 1024 else { throw invalid }
            if depth?.width != target.width || depth?.height != target.height {
                let desc = MTLTextureDescriptor.texture2DDescriptor(
                    pixelFormat: .depth32Float, width: target.width, height: target.height, mipmapped: false)
                desc.usage = .renderTarget
                desc.storageMode = .private
                depth = device.makeTexture(descriptor: desc)
            }
            guard let depth, let start = raw.baseAddress
            else { throw NCLMetalEngine.Failure.unavailable("GL frame allocation") }
            let pass = MTLRenderPassDescriptor()
            let color = pass.colorAttachments[0]!
            color.texture = target
            color.loadAction = .clear
            color.storeAction = .store
            func channel(_ shift: Int) -> Double { Double((clear >> shift) & 255) / 255 }
            color.clearColor = MTLClearColorMake(channel(0), channel(8), channel(16), channel(24))
            pass.depthAttachment.texture = depth
            pass.depthAttachment.clearDepth = 1
            pass.depthAttachment.loadAction = .clear
            pass.depthAttachment.storeAction = .dontCare
            guard let encoder = command.makeRenderCommandEncoder(descriptor: pass) else { throw invalid }
            defer { encoder.endEncoding() }
            let unit: [Float] = [1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,0,1]
            let identity = unit + unit
            var pos = 4
            for _ in 0..<draws {
                guard pos + 4 <= end else { throw invalid }
                let count = word(pos), flags = word(pos+1), w = word(pos+2), h = word(pos+3)
                pos += 4
                let matrices = flags & 256 != 0 ? 32 : 0
                guard (1...6144).contains(count), count % 3 == 0, flags <= (direct ? 0xffffff : 127),
                      (w == 0 ? (direct && h > 0 && h <= images.count) :
                       ((1...2048).contains(w) && (1...2048).contains(h))),
                      pos + matrices + count * 10 + w * h <= end else { throw invalid }
                let header = pos - 2
                let vertices = pos + matrices
                for _ in 0..<(matrices + count * 10) {
                    let f = raw.loadUnaligned(fromByteOffset: pos * 4, as: Float.self)
                    guard f.isFinite, abs(f) <= 1e6 else { throw invalid }
                    pos += 1
                }
                if matrices != 0 {
                    encoder.setVertexBytes(start + (vertices - 32) * 4, length: 128, index: 1)
                } else {
                    identity.withUnsafeBytes { encoder.setVertexBytes($0.baseAddress!, length: 128, index: 1) }
                }
                let mesh = Data(bytes: start + vertices * 4, count: count * 40)
                let buffer: MTLBuffer
                if let cached = meshes.get(mesh) {
                    buffer = cached
                    meshHits += 1
                } else {
                    guard let created = device.makeBuffer(bytes: start + vertices * 4,
                        length: count * 40, options: .storageModeShared) else { throw invalid }
                    buffer = created
                    meshes.add(mesh, created, created.allocatedSize)
                }
                let image: MTLTexture
                if w == 0 {
                    image = images[h-1]
                } else {
                    var key = Data(bytes: start + header * 4, count: 8)
                    key.append(contentsOf: raw[(pos * 4)..<((pos + w * h) * 4)])
                    image = try texture(key, width: w, height: h, cache: direct || data.count <= 4032)
                }
                images.append(image)
                var cutout: UInt32 = direct ? UInt32(flags) : 0
                encoder.setFragmentBytes(&cutout, length: 4, index: 0)
                encoder.setFrontFacing(.counterClockwise)
                encoder.setCullMode(flags & 128 != 0 ? .back : .none)
                pos += w * h
                encoder.setRenderPipelineState(flags & 4 == 0 ? solid : blended)
                encoder.setDepthStencilState(try depthState(flags))
                encoder.setVertexBuffer(buffer, offset: 0, index: 0)
                encoder.setFragmentTexture(image, index: 0)
                encoder.drawPrimitives(type: .triangle, vertexStart: 0, vertexCount: count)
            }
            guard pos == end else { throw invalid }
        }
    }
}
