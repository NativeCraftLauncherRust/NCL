// SPDX-License-Identifier: GPL-2.0-or-later
import Combine
import MetalKit
import SwiftUI

struct NCLMetalTest: View {
    @State private var paused = false
    @State private var status = "Checking Metal…"
    @State private var failed = false

    var body: some View {
        VStack(spacing: 16) {
            Text("NCL   /   NATIVE METAL").font(.caption.monospaced().bold()).tracking(2)
            if !failed {
                NCLTriangleSurface(paused: paused) { message, error in
                    status = message
                    failed = error
                }
                .accessibilityLabel("Metal RGB triangle")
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
            driver.engine = engine
            view.delegate = driver
            driver.publish("\(device.name) · 5 pixel checks passed", false)
        } catch {
            driver.publish(error.localizedDescription, true)
        }
        return view
    }

    func updateUIView(_ view: MTKView, context: Context) {
        let driver = context.coordinator
        driver.remoteAngle = remoteAngle
        view.isPaused = paused || driver.engine == nil || remoteAngle != nil
        view.enableSetNeedsDisplay = remoteAngle != nil
        if remoteAngle != nil { view.setNeedsDisplay() }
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
                let command = try engine.encode(target: drawable.texture, angle: remoteAngle ?? angle)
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
    @State private var rotation: Float = 0
    @State private var failure: String?

    var body: some View {
        ZStack {
            Color.clear.frame(width: 1, height: 1)
            if serial != 0 {
                VStack(spacing: 4) {
                    NCLTriangleSurface(paused: true, remoteAngle: rotation) { text, failed in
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
