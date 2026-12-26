// SPDX-License-Identifier: GPL-2.0-or-later
import Foundation
import Metal

@main
struct TriangleCheck {
    static func main() {
        do { try check() }
        catch { print("FAIL: \(error.localizedDescription)"); exit(1) }
    }

    static func check() throws {
        guard let device = MTLCreateSystemDefaultDevice() else {
            print("SKIP: no Metal GPU. Run the pixel check on an Apple device.")
            exit(77)
        }
        print("GPU: \(device.name)")
        let engine = try NCLMetalEngine(device: device)
        try engine.checkPixels()
        print("PASS: RGB triangle")
        // A near red quad, a farther green quad and a transparent cutout.
        // All reuse one white texel. Neither later draw may overwrite red.
        var words: [UInt32] = [0, 0xff000000, 3, (480 << 16) | 854]
        let corners: [(Float,Float)] = [(-1,-1),(1,-1),(1,1),(-1,-1),(1,1),(-1,1)]
        for index in 0..<3 {
            words += [6, index == 2 ? 11 : 3, index == 0 ? 1 : 0, 1]
            let z: Float = [0.0, 0.5, -0.5][index]
            let tint: [Float] = index == 0 ? [1,0,0,1] : [0,1,0,index == 1 ? 1 : 0]
            for (x,y) in corners {
                let fields: [Float] = [x,y,z,1,0,0] + tint
                words += fields.map { $0.bitPattern }
            }
            if index == 0 { words.append(0xffffffff) }
        }
        words[0] = UInt32(words.count)
        try engine.checkPixels(scene: words.withUnsafeBytes { Data($0) }, direct: true)
        let hits = engine.cacheHits
        try engine.checkPixels(scene: words.withUnsafeBytes { Data($0) }, direct: true)
        precondition(engine.cacheHits.0 > hits.0 && engine.cacheHits.1 >= hits.1 + 3)
        print("PASS: direct texture reuse, depth and alpha cutout, cross-frame Metal buffer and texture hits")
        // Model translates +2; projection scales X by 2 then translates -4.
        // A missing or reversed matrix leaves at least one sample outside.
        var transformed: [UInt32] = [0,0xff000000,1,(480 << 16) | 854,6,259,1,1]
        let matrices: [Float] = [1,0,0,0, 0,1,0,0, 0,0,1,0, 2,0,0,1,
                                 2,0,0,0, 0,1,0,0, 0,0,1,0, -4,0,0,1]
        transformed += matrices.map { $0.bitPattern }
        for (x,y) in corners {
            let vertex: [Float] = [x/2,y,0,1,0,0,1,0,0,1]
            transformed += vertex.map { $0.bitPattern }
        }
        transformed.append(0xffffffff)
        transformed[0] = UInt32(transformed.count)
        try engine.checkPixels(scene: transformed.withUnsafeBytes { Data($0) }, direct: true)
        print("PASS: GPU model and projection order, menu quad")
        // Reject alpha 0.5 against GREATER 0.75, exposing a red clear.
        transformed[1] = 0xff0000ff
        transformed[5] = 259 | 8 | 3584 | 4096 | (192 << 13) | (4 << 21)
        for i in 0..<6 {
            transformed[40+i*10+6] = 0
            transformed[40+i*10+7] = Float(1).bitPattern
            transformed[40+i*10+9] = Float(0.5).bitPattern
        }
        try engine.checkPixels(scene: transformed.withUnsafeBytes { Data($0) }, direct: true)
        print("PASS: Metal-only custom alpha comparison and clear")
        let scene: Data
        if CommandLine.arguments.count >= 2 {
            scene = try Data(contentsOf: URL(fileURLWithPath: CommandLine.arguments[1]))
            precondition(scene == NCLScene.sample, "Guest payload differs from native scene")
        } else {
            scene = NCLScene.sample
        }
        try engine.checkPixels(scene: scene)
        print("PASS: first indexed draw with depth")
        try engine.checkPixels(scene: scene, depthEnabled: false)
        print("PASS: indexed draw without depth")
        try engine.checkPixels(scene: scene)
        print("PASS: indexed texture and depth ON/OFF/ON")
        var invalid = scene
        invalid[168] = 8
        do {
            _ = try NCLScene(device: device, data: invalid)
            fatalError("Out-of-range index accepted")
        } catch NCLMetalEngine.Failure.unavailable("Invalid index") {}
        print("PASS: invalid index rejected")
        if CommandLine.arguments.count >= 3 {
            let gl = try Data(contentsOf: URL(fileURLWithPath: CommandLine.arguments[2]))
            precondition(gl.count == 4032)
            try engine.checkPixels(scene: gl)
            print("PASS: OpenGL to Metal, seven RGBA samples")
        }
        if CommandLine.arguments.count >= 4 {
            let full = try Data(contentsOf: URL(fileURLWithPath: CommandLine.arguments[3]))
            precondition(full.count == 272 + 854 * 480 * 4)
            try engine.checkPixels(scene: full)
            print("PASS: 854x480 Metal presentation, top blue / bottom red")
        }
        print("PASS: five BGRA samples on \(device.name)")
    }
}
