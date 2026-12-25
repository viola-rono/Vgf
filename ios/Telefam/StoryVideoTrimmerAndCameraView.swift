import SwiftUI
import AVFoundation
import AVKit

struct StoryVideoTrimmerView: View {
    @Binding var slide: StoryDraftSlide
    let onPickAnother: () -> Void
    let onRemove: () -> Void
    let onAddText: () -> Void
    let onAddSticker: () -> Void

    @State private var player: AVPlayer?
    @State private var frames: [UIImage] = []
    @State private var isPaused = false

    private var totalMs: Int64 { max(slide.durationMs, 1000) }
    private var maxWindowMs: Int64 { Int64(StoryCatalog.maxVideoDurationSec * 1000) }

    var body: some View {
        VStack(spacing: 10) {
            ZStack {
                RoundedRectangle(cornerRadius: 20).fill(Color.black)
                if let player {
                    VideoPlayer(player: player)
                        .disabled(true)
                        .clipShape(RoundedRectangle(cornerRadius: 20))
                }
                VStack {
                    HStack {
                        Spacer()
                        HStack(spacing: 8) {
                            toolCircle("face.smiling", action: onAddSticker)
                            toolCircle("sparkles", action: onAddText)
                            toolCircle("xmark", action: onRemove)
                        }
                        .padding(10)
                    }
                    Spacer()
                    HStack {
                        toolCircle(isPaused ? "play.fill" : "pause.fill") {
                            isPaused.toggle()
                            if isPaused { player?.pause() } else { player?.play() }
                        }
                        Spacer()
                        Text("\(formatMs(slide.trimEndMs - slide.trimStartMs)) / \(formatMs(totalMs))")
                            .font(.inter(11, weight: .semibold))
                            .foregroundColor(.white)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .background(Color.black.opacity(0.6))
                            .clipShape(Capsule())
                    }
                    .padding(10)
                }
            }
            .frame(height: 350)
            .clipShape(RoundedRectangle(cornerRadius: 20))

            // Real frame-by-frame timeline strip
            GeometryReader { geo in
                let w = max(geo.size.width, 1)
                let startFrac = CGFloat(slide.trimStartMs) / CGFloat(totalMs)
                let endFrac = CGFloat(slide.trimEndMs) / CGFloat(totalMs)

                ZStack(alignment: .leading) {
                    HStack(spacing: 0) {
                        ForEach(Array(frames.enumerated()), id: \.offset) { _, img in
                            Image(uiImage: img)
                                .resizable()
                                .scaledToFill()
                                .frame(width: w / CGFloat(max(frames.count, 1)), height: 56)
                                .clipped()
                        }
                    }
                    .frame(height: 56)
                    .background(Color.gray.opacity(0.25))
                    .clipShape(RoundedRectangle(cornerRadius: 12))

                    RoundedRectangle(cornerRadius: 10)
                        .stroke(Color.telefamRed, lineWidth: 2.5)
                        .frame(width: max((endFrac - startFrac) * w, 18), height: 56)
                        .offset(x: startFrac * w)

                    // Left handle
                    Rectangle()
                        .fill(Color.telefamRed)
                        .frame(width: 14, height: 56)
                        .clipShape(RoundedRectangle(cornerRadius: 6))
                        .offset(x: max(0, startFrac * w))
                        .gesture(DragGesture().onChanged { g in
                            let frac = min(max(g.location.x / w, 0), endFrac - 0.04)
                            let newStart = Int64(frac * CGFloat(totalMs))
                            slide.trimStartMs = newStart
                            slide.trimEndMs = min(slide.trimEndMs, newStart + maxWindowMs)
                            player?.seek(to: CMTime(value: newStart, timescale: 1000))
                        })

                    // Right handle
                    Rectangle()
                        .fill(Color.telefamRed)
                        .frame(width: 14, height: 56)
                        .clipShape(RoundedRectangle(cornerRadius: 6))
                        .offset(x: max(0, min(endFrac * w - 14, w - 14)))
                        .gesture(DragGesture().onChanged { g in
                            let maxFrac = min(1.0, startFrac + CGFloat(maxWindowMs) / CGFloat(totalMs))
                            let frac = min(max(g.location.x / w, startFrac + 0.04), maxFrac)
                            slide.trimEndMs = Int64(frac * CGFloat(totalMs))
                        })
                }
            }
            .frame(height: 56)

            HStack {
                Label(totalMs > maxWindowMs ? "Auto-trimmed to 2:00" : "Max 2:00 • 50 MB", systemImage: "scissors")
                    .font(.inter(12, weight: .medium))
                    .foregroundColor(.secondary)
                Spacer()
                Button("Change", action: onPickAnother)
                    .font(.inter(12, weight: .semibold))
                    .foregroundColor(.primary)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                    .background(Color.secondary.opacity(0.15))
                    .clipShape(Capsule())
            }
        }
        .onAppear(perform: setup)
        .onDisappear { player?.pause() }
    }

    private func toolCircle(_ icon: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: icon)
                .font(.system(size: 15, weight: .semibold))
                .foregroundColor(.white)
                .frame(width: 38, height: 38)
                .background(Color.black.opacity(0.62))
                .clipShape(Circle())
        }
    }

    private func setup() {
        guard let url = slide.videoURL else { return }
        let p = AVPlayer(url: url)
        p.play()
        player = p

        Task.detached {
            let asset = AVAsset(url: url)
            let gen = AVAssetImageGenerator(asset: asset)
            gen.appliesPreferredTrackTransform = true
            gen.maximumSize = CGSize(width: 120, height: 160)
            let sec = max(Double(totalMs) / 1000.0, 1.0)
            var out: [UIImage] = []
            for i in 0..<8 {
                let t = CMTime(seconds: (sec * Double(i)) / 8.0, preferredTimescale: 600)
                if let cg = try? gen.copyCGImage(at: t, actualTime: nil) {
                    out.append(UIImage(cgImage: cg))
                }
            }
            await MainActor.run { frames = out }
        }
    }

    private func formatMs(_ ms: Int64) -> String {
        let s = max(ms / 1000, 0)
        return String(format: "%d:%02d", s / 60, s % 60)
    }
}

struct StoryCameraCaptureView: View {
    let onPhotoCaptured: (UIImage) -> Void
    let onVideoCaptured: (URL, Int64, Int, Int) -> Void
    let onClose: () -> Void

    @StateObject private var controller = StoryCameraController()
    @State private var isVideoMode = false

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            CameraPreviewRepresentable(session: controller.session)
                .ignoresSafeArea()

            VStack {
                HStack {
                    Button(action: {
                        controller.stop()
                        onClose()
                    }) {
                        Image(systemName: "xmark")
                            .font(.system(size: 18, weight: .bold))
                            .foregroundColor(.white)
                            .frame(width: 44, height: 44)
                            .background(Color.black.opacity(0.5))
                            .clipShape(Circle())
                    }
                    Spacer()
                    if controller.isRecording {
                        Text(String(format: "%d:%02d", controller.seconds / 60, controller.seconds % 60))
                            .font(.inter(13, weight: .bold))
                            .foregroundColor(.white)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 6)
                            .background(Color.telefamRed)
                            .clipShape(Capsule())
                    }
                    Spacer()
                    Button(action: { controller.flipCamera() }) {
                        Image(systemName: "arrow.triangle.2.circlepath.camera")
                            .font(.system(size: 17, weight: .semibold))
                            .foregroundColor(.white)
                            .frame(width: 44, height: 44)
                            .background(Color.black.opacity(0.5))
                            .clipShape(Circle())
                    }
                }
                .padding(.horizontal, 16)
                .padding(.top, 12)

                Spacer()

                VStack(spacing: 16) {
                    HStack(spacing: 20) {
                        Button("Photo") { isVideoMode = false }
                            .font(.inter(14, weight: isVideoMode ? .medium : .bold))
                            .foregroundColor(isVideoMode ? .white.opacity(0.55) : .white)
                        Button("Video") { isVideoMode = true }
                            .font(.inter(14, weight: isVideoMode ? .bold : .medium))
                            .foregroundColor(isVideoMode ? .white : .white.opacity(0.55))
                    }
                    .disabled(controller.isRecording)

                    Button {
                        if !isVideoMode {
                            controller.capturePhoto(completion: onPhotoCaptured)
                        } else if controller.isRecording {
                            controller.stopVideoRecording()
                        } else {
                            controller.startVideoRecording(completion: onVideoCaptured)
                        }
                    } label: {
                        ZStack {
                            Circle().stroke(Color.white, lineWidth: 4).frame(width: 78, height: 78)
                            if controller.isRecording {
                                RoundedRectangle(cornerRadius: 6).fill(Color.white).frame(width: 26, height: 26)
                            } else {
                                Circle().fill(isVideoMode ? Color.telefamRed : Color.white).frame(width: 64, height: 64)
                            }
                        }
                    }
                }
                .padding(.bottom, 28)
            }
        }
        .onAppear { controller.start() }
        .onDisappear { controller.stop() }
    }
}

private struct CameraPreviewRepresentable: UIViewRepresentable {
    let session: AVCaptureSession
    func makeUIView(context: Context) -> PreviewUIView {
        let v = PreviewUIView()
        v.videoPreviewLayer.session = session
        v.videoPreviewLayer.videoGravity = .resizeAspectFill
        return v
    }
    func updateUIView(_ uiView: PreviewUIView, context: Context) {}

    final class PreviewUIView: UIView {
        override class var layerClass: AnyClass { AVCaptureVideoPreviewLayer.self }
        var videoPreviewLayer: AVCaptureVideoPreviewLayer { layer as! AVCaptureVideoPreviewLayer }
    }
}

final class StoryCameraController: NSObject, ObservableObject, AVCapturePhotoCaptureDelegate, AVCaptureFileOutputRecordingDelegate {
    let session = AVCaptureSession()
    private let photoOutput = AVCapturePhotoOutput()
    private let movieOutput = AVCaptureMovieFileOutput()
    private var position: AVCaptureDevice.Position = .back
    private var photoCompletion: ((UIImage) -> Void)?
    private var videoCompletion: ((URL, Int64, Int, Int) -> Void)?
    private var timer: Timer?

    @Published var isRecording = false
    @Published var seconds = 0

    func start() {
        AVCaptureDevice.requestAccess(for: .video) { [weak self] granted in
            guard granted, let self else { return }
            self.configure()
            DispatchQueue.global(qos: .userInitiated).async {
                if !self.session.isRunning { self.session.startRunning() }
            }
        }
    }

    func stop() {
        timer?.invalidate()
        timer = nil
        if movieOutput.isRecording { movieOutput.stopRecording() }
        DispatchQueue.global(qos: .userInitiated).async {
            if self.session.isRunning { self.session.stopRunning() }
        }
    }

    func flipCamera() {
        position = (position == .back) ? .front : .back
        configure()
    }

    private func configure() {
        session.beginConfiguration()
        session.inputs.forEach { session.removeInput($0) }
        session.outputs.forEach { session.removeOutput($0) }
        if let cam = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: position),
           let input = try? AVCaptureDeviceInput(device: cam), session.canAddInput(input) {
            session.addInput(input)
        }
        if let mic = AVCaptureDevice.default(for: .audio),
           let micInput = try? AVCaptureDeviceInput(device: mic), session.canAddInput(micInput) {
            session.addInput(micInput)
        }
        if session.canAddOutput(photoOutput) { session.addOutput(photoOutput) }
        if session.canAddOutput(movieOutput) {
            movieOutput.maxRecordedDuration = CMTime(seconds: StoryCatalog.maxVideoDurationSec, preferredTimescale: 600)
            session.addOutput(movieOutput)
        }
        session.commitConfiguration()
    }

    func capturePhoto(completion: @escaping (UIImage) -> Void) {
        photoCompletion = completion
        photoOutput.capturePhoto(with: AVCapturePhotoSettings(), delegate: self)
    }

    func startVideoRecording(completion: @escaping (URL, Int64, Int, Int) -> Void) {
        videoCompletion = completion
        let dest = FileManager.default.temporaryDirectory.appendingPathComponent("story_\(UUID().uuidString).mp4")
        movieOutput.startRecording(to: dest, recordingDelegate: self)
        DispatchQueue.main.async {
            self.isRecording = true
            self.seconds = 0
            self.timer = Timer.scheduledTimer(withTimeInterval: 1.0, repeats: true) { [weak self] _ in
                guard let self else { return }
                self.seconds += 1
                if self.seconds >= 120 { self.stopVideoRecording() }
            }
        }
    }

    func stopVideoRecording() {
        timer?.invalidate()
        timer = nil
        if movieOutput.isRecording { movieOutput.stopRecording() }
    }

    func photoOutput(_ output: AVCapturePhotoOutput, didFinishProcessingPhoto photo: AVCapturePhoto, error: Error?) {
        guard let data = photo.fileDataRepresentation(), let img = UIImage(data: data) else { return }
        DispatchQueue.main.async { self.photoCompletion?(img) }
    }

    func fileOutput(_ output: AVCaptureFileOutput, didFinishRecordingTo outputFileURL: URL, from connections: [AVCaptureConnection], error: Error?) {
        DispatchQueue.main.async {
            self.isRecording = false
            self.timer?.invalidate()
            guard error == nil else { return }
            let dur = Int64(CMTimeGetSeconds(output.recordedDuration) * 1000)
            self.videoCompletion?(outputFileURL, max(dur, 1000), 1080, 1920)
        }
    }
}
