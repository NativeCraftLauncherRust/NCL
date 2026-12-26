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
