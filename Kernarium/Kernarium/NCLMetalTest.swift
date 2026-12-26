// SPDX-License-Identifier: GPL-2.0-or-later
import Combine
import MetalKit
import SwiftUI

struct NCLMetalTest: View {
    @State private var paused = false
    @State private var mesh = true
    @State private var depth = true
    @State private var status = "Checking Metal…"
    @State private var failed = false

    var body: some View {
        VStack(spacing: 16) {
            Text("NCL   /   NATIVE METAL").font(.caption.monospaced().bold()).tracking(2)
            if !failed {
                Picker("Scene", selection: $mesh) {
                    Text("Triangle").tag(false)
                    Text("Texture + depth").tag(true)
                }.pickerStyle(.segmented)
                NCLTriangleSurface(paused: paused, scene: mesh ? NCLScene.sample : nil, depth: depth) { message, error in
                    status = message
                    failed = error
                }
                .accessibilityLabel(mesh ? "Indexed textured quads" : "Metal RGB triangle")
                if mesh {
                    Toggle("Depth test", isOn: $depth)
                    Text(depth ? "Near surface in front" : "Last draw in front").font(.caption)
                }
            }
            Text(status).font(.footnote.monospaced()).multilineTextAlignment(.center)
                .accessibilityIdentifier("nclMetalStatus")
            if !failed {
                Button(paused ? "Resume" : "Pause") { paused.toggle() }
                    .buttonStyle(.borderedProminent)
            }
        }
        .padding()
        .foregroundStyle(.white)
        .background(Color(red: 0.025, green: 0.045, blue: 0.085).ignoresSafeArea())
    }
}

private struct NCLTriangleSurface: UIViewRepresentable {
    let paused: Bool
    var remoteAngle: Float? = nil
    var scene: Data? = nil
    var depth = true
    let report: (String, Bool) -> Void

    func makeCoordinator() -> Driver { Driver() }

    func makeUIView(context: Context) -> MTKView {
        let view = MTKView(frame: .zero, device: MTLCreateSystemDefaultDevice())
        view.colorPixelFormat = NCLMetalEngine.format
        view.preferredFramesPerSecond = 60
        view.framebufferOnly = true
        view.isPaused = true
        let driver = context.coordinator
        driver.report = report
        do {
            guard let device = view.device else { throw NCLMetalEngine.Failure.unavailable("No Metal device") }
            let engine = try NCLMetalEngine(device: device)
            try engine.checkPixels()
            try engine.checkPixels(scene: NCLScene.sample)
            try engine.checkPixels(scene: NCLScene.sample, depthEnabled: false)
            driver.engine = engine
            view.delegate = driver
            driver.publish("\(device.name) · RGB, texture and depth passed", false)
        } catch {
            driver.publish(error.localizedDescription, true)
        }
        return view
    }

    func updateUIView(_ view: MTKView, context: Context) {
        let driver = context.coordinator
        driver.remoteAngle = remoteAngle
        driver.scene = scene
        driver.depth = depth
        view.isPaused = paused || driver.engine == nil || remoteAngle != nil
        view.enableSetNeedsDisplay = view.isPaused
        if view.isPaused { view.setNeedsDisplay() }
    }

    static func dismantleUIView(_ view: MTKView, coordinator: Driver) {
        view.isPaused = true
        view.delegate = nil
        coordinator.report = nil
    }

    @MainActor
    final class Driver: NSObject, MTKViewDelegate {
        var engine: NCLMetalEngine?
        var report: ((String, Bool) -> Void)?
        private var last: CFTimeInterval?
        private var angle: Float = 0
        var remoteAngle: Float?
        var scene: Data?
        var depth = true

        func publish(_ message: String, _ failed: Bool) {
            DispatchQueue.main.async { [weak self] in self?.report?(message, failed) }
        }

        func mtkView(_ view: MTKView, drawableSizeWillChange size: CGSize) {}

        func draw(in view: MTKView) {
            guard let engine, let drawable = view.currentDrawable else { return }
            let now = CACurrentMediaTime()
            angle += Float(min(now - (last ?? now), 0.05)) * 0.55
            last = now
            do {
                let command = try engine.encode(target: drawable.texture, angle: remoteAngle ?? angle,
                                                scene: scene, depthEnabled: depth)
                command.present(drawable)
                command.commit()
            } catch {
                view.isPaused = true
                publish(error.localizedDescription, true)
            }
        }
    }
}

// Only visible during guest-driven traffic. No local rotation in this view.
struct NCLGuestTriangle: View {
    @State private var serial: UInt32 = 0
    @State private var mesh: Data?
    @State private var rotation: Float = 0
    @State private var failure: String?

    var body: some View {
        ZStack {
            Color.clear.frame(width: 1, height: 1)
            if serial != 0 {
                VStack(spacing: 4) {
                    NCLTriangleSurface(paused: true, remoteAngle: rotation, scene: mesh) { text, failed in
                        if failed { failure = text }
                    }
                    .frame(width: 148, height: 148)
                    Text(failure ?? "Linux → Metal  #\(serial)")
                        .font(.caption2.monospaced()).foregroundStyle(.white)
                }
                .padding(8)
                .background(.black.opacity(0.9), in: RoundedRectangle(cornerRadius: 12))
                .padding()
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: Notification.Name("NCLTriangleFrameV1"))) { note in
            guard let id = note.userInfo?["serial"] as? NSNumber,
                  let degrees = note.userInfo?["angle"] as? NSNumber else { return }
            rotation = degrees.floatValue * .pi / 180000
            mesh = note.userInfo?["scene"] as? Data
            serial = id.uint32Value
        }
        .task(id: serial) {
            guard serial != 0 else { return }
            do { try await Task.sleep(nanoseconds: 2_000_000_000) } catch { return }
            serial = 0
            failure = nil
        }
    }
}

// The original guest window remains live for input and fallback. No frame,
// paused GPU or lost producer: remove the overlay instead of freezing the game.
struct NCLGameSurface: View {
    @State private var stats = ""
    @State private var tick = 0
    @State private var frame: Data?
    @State private var serial: UInt32 = 0
    @State private var disabled = false

    var body: some View {
        ZStack {
            Color.clear
            if let frame, !disabled {
                NCLTriangleSurface(paused: true, remoteAngle: 0, scene: frame) { reason, failed in
                    if failed {
                        print("NCL Metal presentation disabled: \(reason)")
                        disabled = true
                    }
                }
                .aspectRatio(frame.withUnsafeBytes { (bytes: UnsafeRawBufferPointer) -> CGFloat in
                    let viewport = bytes.loadUnaligned(fromByteOffset: 12, as: UInt32.self)
                    if viewport != 0 { return CGFloat(viewport & 65535) / CGFloat(max(1, viewport >> 16)) }
                    let width = bytes.loadUnaligned(fromByteOffset: 24, as: UInt32.self)
                    let height = bytes.loadUnaligned(fromByteOffset: 28, as: UInt32.self)
                    return CGFloat(max(1, width)) / CGFloat(max(1, height))
                }, contentMode: .fit)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(Color.black)
                .overlay(alignment: .topLeading) {
                    Text(frame[12...15].contains(where: { $0 != 0 }) ? "Metal Direct · \(serial)" : "Metal · \(serial)").font(.caption2.monospaced())
                        .foregroundStyle(.white).padding(4).background(.black.opacity(0.6))
                }
            }
        }
        .overlay(alignment: .topTrailing) {
            if !stats.isEmpty {
                Text(stats).font(.caption2.monospacedDigit()).foregroundStyle(.white)
                    .padding(5).background(.black.opacity(0.75)).allowsHitTesting(false)
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: Notification.Name("NCLPerfV7"))) { note in
            guard let data = note.userInfo?["scene"] as? Data, data.count == 52 else { return }
            let a = data.withUnsafeBytes { raw in
                (1...12).map { Int(raw.loadUnaligned(fromByteOffset: $0 * 4, as: Int32.self)) }
            }
            let jit = a[5] == -1 ? "off" : a[5] < 0 ? "?" : a[5] == 0 ? "pending" : "\(a[5])ms"
            let gpu = a[8] == 4 ? "Metal only" : a[8] == 1 ? "SW" : a[8] == 2 ? "GL" : "?"
            let cpu = a[2] < 0 ? "?" : "\(a[2])%"
            stats = "\(a[0]) FPS · gap \(max(a[1],a[11]))ms · CPU \(cpu) · \(gpu)\n"
                + "Heap \(a[3])/\(a[4]) MiB · JIT \(jit)\n"
                + "ACK \(a[6]) · drop \(a[7]) · err \(a[10])"
            if a[9] != 0 { stats += a[9] < 0 ? " · loading \(-a[9])ms" : " · world \(a[9])ms" }
            tick &+= 1
        }
        .task(id: tick) {
            do { try await Task.sleep(nanoseconds: 4_000_000_000) } catch { return }
            stats = ""
        }
        .onReceive(NotificationCenter.default.publisher(for: Notification.Name("NCLGameFrameV4"))) { note in
            guard !disabled, let id = note.userInfo?["serial"] as? NSNumber,
                  let data = note.userInfo?["scene"] as? Data, data.count >= 152, data.count != 448 else { return }
            serial = id.uint32Value
            frame = data
        }
        .task(id: serial) {
            guard serial != 0 else { return }
            do { try await Task.sleep(nanoseconds: 1_500_000_000) } catch { return }
            frame = nil
        }
    }
}
