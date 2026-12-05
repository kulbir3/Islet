import AppKit
import SwiftUI

struct IslandView: View {
    @ObservedObject var model: NowPlayingModel
    @ObservedObject var ui: IslandUIState
    var onHover: (Bool) -> Void

    var body: some View {
        let m = ui.metrics
        let size = ui.expanded ? m.expanded : m.compact
        let radius: CGFloat = ui.expanded ? 30 : 12
        let shape = UnevenRoundedRectangle(bottomLeadingRadius: radius, bottomTrailingRadius: radius, style: .continuous)

        ZStack(alignment: .top) {
            Color.black
            if ui.expanded {
                ExpandedCard(model: model, metrics: m)
                    .transition(.opacity)
            } else {
                CompactBar(model: model, metrics: m)
                    .transition(.opacity)
            }
        }
        .frame(width: size.width, height: size.height, alignment: .top)
        .clipShape(shape)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .background(HoverTracker(onChange: onHover))
    }
}

// MARK: - Hover

/// Reports the mouse entering and leaving, even when the app isn't active.
struct HoverTracker: NSViewRepresentable {
    var onChange: (Bool) -> Void

    func makeNSView(context: Context) -> TrackerView {
        let view = TrackerView()
        view.onChange = onChange
        return view
    }

    func updateNSView(_ view: TrackerView, context: Context) {
        view.onChange = onChange
    }

    final class TrackerView: NSView {
        var onChange: ((Bool) -> Void)?
        private var area: NSTrackingArea?

        override func updateTrackingAreas() {
            super.updateTrackingAreas()
            if let area { removeTrackingArea(area) }
            let new = NSTrackingArea(
                rect: .zero,
                options: [.mouseEnteredAndExited, .activeAlways, .inVisibleRect],
                owner: self,
                userInfo: nil
            )
            addTrackingArea(new)
            area = new
        }

        override func mouseEntered(with event: NSEvent) { onChange?(true) }
        override func mouseExited(with event: NSEvent) { onChange?(false) }
    }
}

// MARK: - Compact

struct CompactBar: View {
    @ObservedObject var model: NowPlayingModel
    let metrics: IslandMetrics

    var body: some View {
        HStack(spacing: 0) {
            ArtworkThumb(image: model.artwork, size: 20, radius: 5)
                .padding(.leading, 14)

            if metrics.notchWidth > 0 {
                // Keep the middle empty: that part sits behind the notch
                Spacer(minLength: metrics.notchWidth)
            } else {
                Text(model.track?.title ?? "")
                    .font(.system(size: 12, weight: .medium))
                    .foregroundStyle(.white)
                    .lineLimit(1)
                    .padding(.horizontal, 8)
                Spacer(minLength: 0)
            }

            Bars(isPlaying: model.isPlaying, color: model.accent)
                .padding(.trailing, 14)
        }
        .frame(width: metrics.compact.width, height: metrics.compact.height)
    }
}

/// Bars that move while music plays. They're animated, not tied to the actual audio.
struct Bars: View {
    var isPlaying: Bool
    var color: Color

    var body: some View {
        TimelineView(.animation(minimumInterval: 1.0 / 15.0, paused: !isPlaying)) { ctx in
            let t = ctx.date.timeIntervalSinceReferenceDate
            HStack(alignment: .center, spacing: 2) {
                ForEach(0..<4, id: \.self) { i in
                    let phase = Double(i)
                    let h: Double = isPlaying ? 4 + 10 * abs(sin(t * (2.2 + phase * 0.7) + phase * 1.3)) : 3
                    Capsule()
                        .fill(color)
                        .frame(width: 2.5, height: h)
                }
            }
            .frame(height: 16)
        }
    }
}

// MARK: - Expanded

struct ExpandedCard: View {
    @ObservedObject var model: NowPlayingModel
    let metrics: IslandMetrics

    var body: some View {
        VStack(spacing: 8) {
            HStack(spacing: 14) {
                ArtworkThumb(image: model.artwork, size: 56, radius: 12)
                VStack(alignment: .leading, spacing: 3) {
                    Text(model.track?.title ?? "")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(.white)
                        .lineLimit(1)
                    Text(model.track?.artist ?? "")
                        .font(.system(size: 13))
                        .foregroundStyle(.white.opacity(0.65))
                        .lineLimit(1)
                }
                Spacer(minLength: 0)
            }

            LyricView(model: model)
            ProgressRow(model: model)
            Controls(model: model)
        }
        .padding(.horizontal, 22)
        .padding(.top, metrics.contentTop)
        .padding(.bottom, 14)
        .frame(width: metrics.expanded.width, height: metrics.expanded.height, alignment: .top)
    }
}

struct LyricView: View {
    @ObservedObject var model: NowPlayingModel

    var body: some View {
        TimelineView(.periodic(from: .now, by: 0.25)) { ctx in
            let text = model.lyricText(at: model.position(at: ctx.date))
            ZStack {
                Text(text)
                    .id(text)
                    .font(.system(size: 14, weight: .semibold, design: .rounded))
                    .foregroundStyle(model.accent)
                    .multilineTextAlignment(.center)
                    .lineLimit(2)
                    .transition(.opacity)
            }
            .frame(maxWidth: .infinity, minHeight: 36)
            .animation(.easeOut(duration: 0.25), value: text)
        }
    }
}

struct ProgressRow: View {
    @ObservedObject var model: NowPlayingModel
    @State private var dragFraction: Double?

    var body: some View {
        TimelineView(.periodic(from: .now, by: 0.25)) { ctx in
            let duration = model.track?.duration ?? 0
            let position = model.position(at: ctx.date)
            let fraction = duration > 0 ? (dragFraction ?? position / duration) : 0

            HStack(spacing: 8) {
                Text(format(dragFraction.map { $0 * duration } ?? position))
                    .frame(width: 34, alignment: .trailing)

                GeometryReader { geo in
                    ZStack(alignment: .leading) {
                        Capsule().fill(Color.white.opacity(0.2)).frame(height: 5)
                        Capsule().fill(model.accent)
                            .frame(width: max(0, geo.size.width * fraction), height: 5)
                    }
                    .frame(width: geo.size.width, height: geo.size.height)
                    .contentShape(Rectangle())
                    .gesture(
                        DragGesture(minimumDistance: 0)
                            .onChanged { value in
                                dragFraction = clamp(value.location.x / max(geo.size.width, 1))
                            }
                            .onEnded { value in
                                let f = clamp(value.location.x / max(geo.size.width, 1))
                                dragFraction = nil
                                if duration > 0 { model.seek(to: f * duration) }
                            }
                    )
                }
                .frame(height: 16)

                Text(format(duration))
                    .frame(width: 34, alignment: .leading)
            }
            .font(.system(size: 11).monospacedDigit())
            .foregroundStyle(.white.opacity(0.6))
        }
    }

    private func clamp(_ x: Double) -> Double { min(max(x, 0), 1) }

    private func format(_ t: TimeInterval) -> String {
        guard t.isFinite, t >= 0 else { return "0:00" }
        let s = Int(t)
        return String(format: "%d:%02d", s / 60, s % 60)
    }
}

struct Controls: View {
    @ObservedObject var model: NowPlayingModel

    var body: some View {
        HStack(spacing: 34) {
            button("backward.fill", size: 18) { model.previous() }
            button(model.isPlaying ? "pause.fill" : "play.fill", size: 24) { model.togglePlayPause() }
            button("forward.fill", size: 18) { model.next() }
        }
        .frame(maxWidth: .infinity)
        .frame(height: 30)
    }

    private func button(_ symbol: String, size: CGFloat, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: size))
                .foregroundStyle(.white)
                .frame(width: 36, height: 30)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

// MARK: - Shared

struct ArtworkThumb: View {
    let image: NSImage?
    let size: CGFloat
    var radius: CGFloat = 5

    var body: some View {
        Group {
            if let image {
                Image(nsImage: image).resizable().scaledToFill()
            } else {
                ZStack {
                    Color.white.opacity(0.12)
                    Image(systemName: "music.note")
                        .font(.system(size: size * 0.4))
                        .foregroundStyle(.white.opacity(0.6))
                }
            }
        }
        .frame(width: size, height: size)
        .clipShape(RoundedRectangle(cornerRadius: radius, style: .continuous))
    }
}
