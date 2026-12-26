// SPDX-License-Identifier: GPL-2.0-or-later
import Foundation
import Metal

/// V2 scene layout: two header words, eight packed xyzuv vertices, twelve
/// UInt16 indices and 8x8 RGBA8 texels. Offsets are relative to the payload.
struct NCLScene {
    static let sample: Data = {
        var data = Data()
        let header: [UInt32] = [0x000c0008, 0x00080008]
        let points: [Float] = [
            -0.8, 0.65, 0.2, 0, 0,     0.3, 0.65, 0.2, 0.5, 0,
             0.3, -0.35, 0.2, 0.5, 1, -0.8, -0.35, 0.2, 0, 1,
            -0.3, 0.35, 0.8, 0.5, 0,   0.8, 0.35, 0.8, 1, 0,
             0.8, -0.65, 0.8, 1, 1,   -0.3, -0.65, 0.8, 0.5, 1,
        ]
        let indices: [UInt16] = [0,1,2, 0,2,3, 4,5,6, 4,6,7]
        let pixels: [UInt32] = (0..<64).map { i in
            let odd = (i % 8 + i / 8) % 2 == 1
            if i % 8 < 4 { return odd ? 0xff36cffa : 0xffc8e52a }
            return odd ? 0xffad4798 : 0xff7539e0
        }
        header.withUnsafeBytes { data.append(contentsOf: $0) }
        points.withUnsafeBytes { data.append(contentsOf: $0) }
        indices.withUnsafeBytes { data.append(contentsOf: $0) }
        pixels.withUnsafeBytes { data.append(contentsOf: $0) }
        return data
    }()

    let bytes: Data
    let vertex: MTLBuffer
    let index: MTLBuffer
    let texture: MTLTexture

    init(device: MTLDevice, data: Data) throws {
        guard data.count == 448 else { throw NCLMetalEngine.Failure.unavailable("Wrong mesh size") }
        let pair = try data.withUnsafeBytes { raw -> (MTLBuffer, MTLBuffer) in
            guard raw.loadUnaligned(as: UInt32.self) == 0x000c0008,
                  raw.loadUnaligned(fromByteOffset: 4, as: UInt32.self) == 0x00080008 else {
                throw NCLMetalEngine.Failure.unavailable("Invalid scene dimensions")
            }
            for i in 0..<40 {
                let f = raw.loadUnaligned(fromByteOffset: 8 + i * 4, as: Float.self)
                guard f.isFinite, f <= 1, f >= (i % 5 < 2 ? -1 : 0) else {
                    throw NCLMetalEngine.Failure.unavailable("Invalid vertex")
                }
            }
            for i in 0..<12 {
                guard raw.loadUnaligned(fromByteOffset: 168 + i * 2, as: UInt16.self) < 8 else {
                    throw NCLMetalEngine.Failure.unavailable("Invalid index")
                }
            }
            guard let start = raw.baseAddress,
                  let v = device.makeBuffer(bytes: start + 8, length: 160, options: .storageModeShared),
                  let i = device.makeBuffer(bytes: start + 168, length: 24, options: .storageModeShared)
            else { throw NCLMetalEngine.Failure.unavailable("Mesh allocation failed") }
            return (v, i)
        }
        let desc = MTLTextureDescriptor.texture2DDescriptor(
            pixelFormat: .rgba8Unorm, width: 8, height: 8, mipmapped: false)
        desc.usage = .shaderRead
        guard let tex = device.makeTexture(descriptor: desc) else {
            throw NCLMetalEngine.Failure.unavailable("Texture allocation failed")
        }
        data.withUnsafeBytes { raw in
            tex.replace(region: MTLRegionMake2D(0, 0, 8, 8), mipmapLevel: 0,
                        withBytes: raw.baseAddress! + 192, bytesPerRow: 32)
        }
        bytes = data
        vertex = pair.0
        index = pair.1
        texture = tex
    }
}
