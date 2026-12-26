// SPDX-License-Identifier: GPL-2.0-or-later
import Foundation
import Metal

@main
struct TriangleCheck {
    static func main() throws {
        guard let device = MTLCreateSystemDefaultDevice() else {
            print("SKIP: no Metal GPU. Run the pixel check on an Apple device.")
            exit(77)
        }
        print("GPU: \(device.name)")
        let engine = try NCLMetalEngine(device: device)
        try engine.checkPixels()
        print("PASS: five BGRA samples on \(device.name)")
    }
}
