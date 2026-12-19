import AppKit
import SwiftUI

struct IslandView: View {
    @ObservedObject var model: NowPlayingModel
    @ObservedObject var ui: IslandUIState
    var actions: IslandActions
    var onHover: (Bool) -> Void
    @ObservedObject var settings = AppSettings.shared
    @ObservedObject var timer = CountdownTimer.shared

    var body: some View {
        let m = ui.metrics
        let kind = IslandLayout.kind(hud: ui.hud, hasTrack: model.track != nil, timerActive: timer.isActive)
        let compact = m.compact(for: kind, settings: settings)
        let size = ui.expanded ? m.expanded : compact
        let radius: CGFloat = ui.expanded ? 30 : min(12, compact.height / 2)
        let shape = UnevenRoundedRectangle(bottomLeadingRadius: radius, bottomTrailingRadius: radius, style: .continuous)

        ZStack(alignment: .top) {
            IslandBackground(theme: settings.theme, accent: model.accent)
            if ui.expanded {
                ExpandedCard(model: model, ui: ui, metrics: m)
                    .transition(.opacity)
            } else {
                compactContent(kind: kind, metrics: m, size: compact)
                    .transition(.opacity)
            }
        }
        .frame(width: size.width, height: size.height, alignment: .top)
        .clipShape(shape)
        .overlay(alignment: .top) {
            if ui.dropTargeted {
                shape.stroke(model.accent.opacity(0.8), lineWidth: 2)
                    .frame(width: size.width, height: size.height)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .background(HoverTracker(onChange: onHover))
        .onDrop(of: [.fileURL], isTargeted: $ui.dropTargeted) { providers in
            guard AppSettings.shared.shelfEnabled else { return false }
            for provider in providers {
                _ = provider.loadObject(ofClass: URL.self) { url, _ in
                    guard let url else { return }
                    Task { @MainActor in FileShelf.shared.add([url]) }
                }
            }
            return true
        }
        .contextMenu { menuItems }
    }

    @ViewBuilder
    private func compactContent(kind: CompactKind, metrics: IslandMetrics, size: CGSize) -> some View {
        switch kind {
        case .music:
            MusicCompact(model: model, timer: timer, look: metrics.effectiveLook(settings.musicLook), metrics: metrics, size: size)
        case .idle:
            IdleCompact(metrics: metrics, size: size, mode: settings.idleMode, nepali: settings.nepaliDate)
        case .timer:
            TimerCompact(timer: timer, accent: model.accent, metrics: metrics, size: size)
        case .hud:
            HUDCompact(hud: ui.hud, metrics: metrics, size: size, accent: model.accent)
        }
    }

    @ViewBuilder
    private var menuItems: some View {
        if model.track != nil {
            Button(model.isPlaying ? "Pause" : "Play") { model.togglePlayPause() }
            Button("Next song") { model.next() }
            Button("Previous song") { model.previous() }
            Divider()
        }

        Menu("Timer") {
            ForEach([5, 10, 15, 25, 45], id: \.self) { minutes in
                Button(minutes == 25 ? "Focus for 25 minutes" : "\(minutes) minutes") {
                    timer.start(seconds: Double(minutes) * 60, focus: minutes == 25)
                }
            }
            if timer.isActive {
                Divider()
                if timer.state == .running { Button("Pause") { timer.pause() } }
                if timer.state == .paused { Button("Resume") { timer.resume() } }
                if timer.state != .ringing { Button("Add a minute") { timer.add(seconds: 60) } }
                Button(timer.state == .ringing ? "Dismiss" : "Cancel timer") { timer.cancel() }
            }
        }

        if settings.shelfEnabled {
            Button("File shelf") { actions.openShelf() }
        }
        Button("Clipboard history…") { actions.showClipboard() }
        Button("Listening stats…") { actions.showStats() }
        Button("Pick a colour") { actions.pickColor() }

        Divider()
        Button("Settings…") { actions.showSettings() }
        Button("Quit Islet") { actions.quit() }
    }
}

// MARK: - Themes

struct IslandBackground: View {
    let theme: IslandTheme
    let accent: Color

    var body: some View {
        switch theme {
        case .midnight:
            Color.black
        case .graphite:
            Color(white: 0.13)
        case .albumTint:
            ZStack {
                Color.black
                accent.opacity(0.30)
            }
        case .glass:
            ZStack {
                Rectangle().fill(.ultraThinMaterial)
                Color.black.opacity(0.35)
            }
        }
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

// MARK: - Closed: music

struct MusicCompact: View {
    @ObservedObject var model: NowPlayingModel
    @ObservedObject var timer: CountdownTimer
    let look: MusicLook
    let metrics: IslandMetrics
    let size: CGSize

    var body: some View {
        switch look {
        case .circle:
            ArtworkThumb(image: model.artwork, size: size.height, radius: size.height / 2)
                .frame(width: size.width, height: size.height)
        case .line:
            LineProgress(model: model)
                .frame(width: size.width, height: size.height)
        case .pill, .small, .tiny:
            bar
        }
    }

    private var artSize: CGFloat { look == .pill ? 20 : look == .small ? 16 : 14 }
    private var edge: CGFloat { look == .pill ? 14 : look == .small ? 10 : 8 }

    private var bar: some View {
        HStack(spacing: 0) {
            ArtworkThumb(image: model.artwork, size: artSize, radius: 5)
                .padding(.leading, edge)

            if metrics.notchWidth > 0 {
                // Keep the middle empty: that part sits behind the notch
                Spacer(minLength: metrics.notchWidth)
            } else {
                if look != .tiny {
                    Text(model.track?.title ?? "")
                        .font(.system(size: look == .pill ? 12 : 11, weight: .medium))
                        .foregroundStyle(.white)
                        .lineLimit(1)
                        .padding(.horizontal, 8)
                }
                Spacer(minLength: 0)
            }

            Group {
                if timer.isActive {
                    TimerBadge(timer: timer, color: model.accent)
                } else {
                    Bars(isPlaying: model.isPlaying, color: model.accent)
                }
            }
            .padding(.trailing, edge)
        }
        .frame(width: size.width, height: size.height)
    }
}

/// The slim line: a thin bar that fills as the song plays.
struct LineProgress: View {
    @ObservedObject var model: NowPlayingModel

    var body: some View {
        TimelineView(.animation(minimumInterval: 0.5, paused: !model.isPlaying)) { ctx in
            let duration = model.track?.duration ?? 0
            let fraction = duration > 0 ? min(max(model.position(at: ctx.date) / duration, 0), 1) : 0
            GeometryReader { geo in
                ZStack(alignment: .leading) {
                    Rectangle().fill(Color.white.opacity(0.18))
                    Rectangle().fill(model.accent).frame(width: geo.size.width * fraction)
                }
            }
        }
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

struct TimerBadge: View {
    @ObservedObject var timer: CountdownTimer
    var color: Color

    var body: some View {
        TimelineView(.periodic(from: .now, by: 0.5)) { ctx in
            let flash = Int(ctx.date.timeIntervalSinceReferenceDate * 2) % 2 == 0
            let tint: Color = {
                switch timer.state {
                case .ringing: return flash ? .red : .white
                case .paused: return .white.opacity(0.5)
                default: return color
                }
            }()
            HStack(spacing: 3) {
                Image(systemName: timer.focus ? "scope" : "timer")
                    .font(.system(size: 9))
                Text(formatClock(timer.remaining))
                    .font(.system(size: 11, weight: .medium).monospacedDigit())
            }
            .foregroundStyle(tint)
        }
    }
}

// MARK: - Closed: clock, timer, message

struct IdleCompact: View {
    let metrics: IslandMetrics
    let size: CGSize
    let mode: IdleMode
    let nepali: NepaliDateStyle

    var body: some View {
        TimelineView(.periodic(from: .now, by: 1)) { ctx in
            let clock = Text(ctx.date, format: .dateTime.hour().minute())
                .font(.system(size: 12, weight: .semibold).monospacedDigit())
                .foregroundStyle(.white)
            let date = Text(IdleText.date(ctx.date, style: nepali))
                .font(.system(size: 11))
                .foregroundStyle(.white.opacity(0.7))
                .lineLimit(1)

            if metrics.notchWidth > 0 {
                HStack(spacing: 0) {
                    clock.padding(.leading, 14)
                    Spacer(minLength: metrics.notchWidth)
                    if mode == .clockDate { date.padding(.trailing, 14) }
                }
                .frame(width: size.width, height: size.height)
            } else if mode == .clockDate {
                HStack(spacing: 8) {
                    clock
                    date
                }
                .frame(width: size.width, height: size.height)
            } else {
                clock.frame(width: size.width, height: size.height)
            }
        }
    }
}

enum IdleText {
    private static let short: DateFormatter = {
        let f = DateFormatter()
        f.setLocalizedDateFormatFromTemplate("EEEd")
        return f
    }()

    /// "Sat 19", and with the Nepali date on, "Sat 19 · Poush 4".
    static func date(_ date: Date, style: NepaliDateStyle) -> String {
        var parts = [short.string(from: date)]
        if style != .off, let bs = NepaliDate.monthDay(date, inNepali: style == .nepali) {
            parts.append(bs)
        }
        return parts.joined(separator: " · ")
    }
}

struct TimerCompact: View {
    @ObservedObject var timer: CountdownTimer
    let accent: Color
    let metrics: IslandMetrics
    let size: CGSize

    var body: some View {
        HStack(spacing: 0) {
            Image(systemName: timer.focus ? "scope" : "timer")
                .font(.system(size: 12))
                .foregroundStyle(accent)
                .padding(.leading, 14)
            Spacer(minLength: max(metrics.notchWidth, 8))
            TimerBadge(timer: timer, color: accent)
                .padding(.trailing, 14)
        }
        .frame(width: size.width, height: size.height)
    }
}

struct HUDCompact: View {
    let hud: HUD?
    let metrics: IslandMetrics
    let size: CGSize
    let accent: Color

    var body: some View {
        HStack(spacing: 8) {
            icon.padding(.leading, 14)
            if metrics.notchWidth > 0 { Spacer(minLength: metrics.notchWidth) }
            right.padding(.trailing, 14)
        }
        .frame(width: size.width, height: size.height)
    }

    @ViewBuilder
    private var icon: some View {
        switch hud {
        case .volume(let v)?:
            Image(systemName: v == 0 ? "speaker.slash.fill" : v < 33 ? "speaker.wave.1.fill" : v < 66 ? "speaker.wave.2.fill" : "speaker.wave.3.fill")
                .font(.system(size: 12))
                .foregroundStyle(.white)
        case .message(_, let symbol)?:
            Image(systemName: symbol)
                .font(.system(size: 12))
                .foregroundStyle(accent)
        case nil:
            EmptyView()
        }
    }

    @ViewBuilder
    private var right: some View {
        switch hud {
        case .volume(let v)?:
            HStack(spacing: 6) {
                GeometryReader { geo in
                    ZStack(alignment: .leading) {
                        Capsule().fill(Color.white.opacity(0.2))
                        Capsule().fill(accent).frame(width: geo.size.width * Double(v) / 100)
                    }
                }
                .frame(minWidth: 40, maxWidth: .infinity)
                .frame(height: 4)
                Text("\(v)")
                    .font(.system(size: 11, weight: .medium).monospacedDigit())
                    .foregroundStyle(.white.opacity(0.8))
                    .frame(width: 24, alignment: .trailing)
            }
        case .message(let text, _)?:
            Text(text)
                .font(.system(size: 11, weight: .medium))
                .foregroundStyle(.white)
                .lineLimit(1)
                .minimumScaleFactor(0.7)
                .frame(maxWidth: .infinity, alignment: metrics.notchWidth > 0 ? .trailing : .leading)
        case nil:
            EmptyView()
        }
    }
}

// MARK: - Open

struct ExpandedCard: View {
    @ObservedObject var model: NowPlayingModel
    @ObservedObject var ui: IslandUIState
    let metrics: IslandMetrics
    @ObservedObject var settings = AppSettings.shared
    @ObservedObject var timer = CountdownTimer.shared
    @ObservedObject var shelf = FileShelf.shared

    var body: some View {
        VStack(spacing: 8) {
            switch ui.page {
            case .now:
                if model.track != nil {
                    MusicPage(model: model, ui: ui, settings: settings)
                } else {
                    IdlePage(ui: ui, settings: settings, hasTrack: false)
                }
            case .timer:
                TimerPage(ui: ui, settings: settings, timer: timer, accent: model.accent, hasTrack: model.track != nil)
            case .shelf:
                ShelfPage(ui: ui, settings: settings, shelf: shelf, hasTrack: model.track != nil)
            }
        }
        .padding(.horizontal, 22)
        .padding(.top, metrics.contentTop)
        .padding(.bottom, 14)
        .frame(width: metrics.expanded.width, height: metrics.expanded.height, alignment: .top)
        .overlay(alignment: .bottom) {
            if case .volume(let v)? = ui.hud {
                GeometryReader { geo in
                    ZStack(alignment: .leading) {
                        Rectangle().fill(Color.white.opacity(0.15))
                        Rectangle().fill(model.accent).frame(width: geo.size.width * Double(v) / 100)
                    }
                }
                .frame(height: 4)
            }
        }
    }
}

/// The icons that switch between the island's pages.
struct PageSwitcher: View {
    @ObservedObject var ui: IslandUIState
    @ObservedObject var settings: AppSettings
    let hasTrack: Bool

    var body: some View {
        HStack(spacing: 2) {
            item(.now, hasTrack ? "music.note" : "clock")
            item(.timer, "timer")
            if settings.shelfEnabled { item(.shelf, "tray.full") }
        }
    }

    private func item(_ page: IslandPage, _ symbol: String) -> some View {
        Button {
            withAnimation(.easeOut(duration: 0.15)) { ui.page = page }
        } label: {
            Image(systemName: symbol)
                .font(.system(size: 11, weight: .semibold))
                .foregroundStyle(ui.page == page ? Color.white : Color.white.opacity(0.4))
                .frame(width: 24, height: 22)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

struct MusicPage: View {
    @ObservedObject var model: NowPlayingModel
    @ObservedObject var ui: IslandUIState
    @ObservedObject var settings: AppSettings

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
                PageSwitcher(ui: ui, settings: settings, hasTrack: true)
                    .frame(height: 56, alignment: .top)
            }

            if settings.showLyrics {
                LyricView(model: model)
            } else {
                Color.clear.frame(height: 36)
            }
            ProgressRow(model: model)
            Controls(model: model)
        }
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

/// Nothing is playing: the time and the date, in English and, if you like, the Nepali one too.
struct IdlePage: View {
    @ObservedObject var ui: IslandUIState
    @ObservedObject var settings: AppSettings
    let hasTrack: Bool

    var body: some View {
        VStack(spacing: 4) {
            HStack {
                Spacer()
                PageSwitcher(ui: ui, settings: settings, hasTrack: hasTrack)
            }
            TimelineView(.periodic(from: .now, by: 1)) { ctx in
                VStack(spacing: 4) {
                    Text(ctx.date, format: .dateTime.hour().minute())
                        .font(.system(size: 46, weight: .light, design: .rounded).monospacedDigit())
                        .foregroundStyle(.white)
                    Text(ctx.date, format: .dateTime.weekday(.wide).month(.wide).day())
                        .font(.system(size: 13))
                        .foregroundStyle(.white.opacity(0.7))
                    if settings.nepaliDate != .off,
                       let bs = NepaliDate.long(ctx.date, inNepali: settings.nepaliDate == .nepali) {
                        Text(bs)
                            .font(.system(size: 13, weight: .medium))
                            .foregroundStyle(.white.opacity(0.85))
                    }
                }
            }
            Spacer(minLength: 0)
        }
    }
}

struct TimerPage: View {
    @ObservedObject var ui: IslandUIState
    @ObservedObject var settings: AppSettings
    @ObservedObject var timer: CountdownTimer
    let accent: Color
    let hasTrack: Bool
    @State private var custom = 20

    var body: some View {
        VStack(spacing: 10) {
            HStack {
                Text(title)
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(.white)
                Spacer()
                PageSwitcher(ui: ui, settings: settings, hasTrack: hasTrack)
            }
            if timer.isActive { running } else { setup }
            Spacer(minLength: 0)
        }
    }

    private var title: String {
        if timer.state == .ringing { return "Time's up" }
        return timer.focus ? "Focus" : "Timer"
    }

    private var setup: some View {
        VStack(spacing: 12) {
            HStack(spacing: 8) {
                ForEach([5, 10, 15, 25, 45], id: \.self) { minutes in
                    Button {
                        timer.start(seconds: Double(minutes) * 60, focus: minutes == 25)
                    } label: {
                        HStack(spacing: 3) {
                            if minutes == 25 { Image(systemName: "scope").font(.system(size: 10)) }
                            Text("\(minutes)m")
                        }
                        .font(.system(size: 13, weight: .medium))
                        .foregroundStyle(minutes == 25 ? accent : .white)
                        .frame(maxWidth: .infinity)
                        .frame(height: 32)
                        .background(Capsule().fill(Color.white.opacity(0.12)))
                    }
                    .buttonStyle(.plain)
                }
            }
            HStack {
                Stepper(value: $custom, in: 1...240) {
                    Text("Custom: \(custom) min")
                        .font(.system(size: 13))
                        .foregroundStyle(.white.opacity(0.8))
                }
                Button("Start") { timer.start(seconds: Double(custom) * 60) }
            }
        }
    }

    private var running: some View {
        HStack(spacing: 22) {
            ZStack {
                Circle().stroke(Color.white.opacity(0.15), lineWidth: 6)
                Circle()
                    .trim(from: 0, to: timer.state == .ringing ? 1 : timer.fraction)
                    .stroke(timer.state == .ringing ? Color.red : accent, style: StrokeStyle(lineWidth: 6, lineCap: .round))
                    .rotationEffect(.degrees(-90))
                Text(formatClock(timer.remaining))
                    .font(.system(size: 17, weight: .semibold).monospacedDigit())
                    .foregroundStyle(.white)
            }
            .frame(width: 92, height: 92)

            VStack(spacing: 8) {
                HStack(spacing: 8) {
                    if timer.state == .running { chip("Pause") { timer.pause() } }
                    if timer.state == .paused { chip("Resume") { timer.resume() } }
                    if timer.state != .ringing { chip("+1 min") { timer.add(seconds: 60) } }
                }
                chip(timer.state == .ringing ? "Dismiss" : "Cancel") { timer.cancel() }
            }
            .frame(maxWidth: .infinity)
        }
    }

    private func chip(_ title: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(.white)
                .frame(maxWidth: .infinity)
                .frame(height: 30)
                .background(Capsule().fill(Color.white.opacity(0.14)))
        }
        .buttonStyle(.plain)
    }
}

struct ShelfPage: View {
    @ObservedObject var ui: IslandUIState
    @ObservedObject var settings: AppSettings
    @ObservedObject var shelf: FileShelf
    let hasTrack: Bool

    var body: some View {
        VStack(spacing: 10) {
            HStack {
                Text("File shelf")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(.white)
                Spacer()
                if !shelf.items.isEmpty {
                    Button("Clear") { shelf.clear() }
                        .buttonStyle(.plain)
                        .font(.system(size: 12))
                        .foregroundStyle(.white.opacity(0.6))
                }
                PageSwitcher(ui: ui, settings: settings, hasTrack: hasTrack)
            }

            if shelf.items.isEmpty {
                Text("Drop files here to keep them for later")
                    .font(.system(size: 13))
                    .foregroundStyle(.white.opacity(0.55))
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .overlay(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .strokeBorder(Color.white.opacity(0.2), style: StrokeStyle(lineWidth: 1, dash: [5]))
                    )
            } else {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 10) {
                        ForEach(shelf.items) { item in
                            ShelfChip(item: item, shelf: shelf)
                        }
                    }
                    .padding(.vertical, 2)
                }
                .frame(maxHeight: .infinity)
            }
        }
        .onAppear { shelf.prune() }
    }
}

struct ShelfChip: View {
    let item: FileShelf.Item
    @ObservedObject var shelf: FileShelf
    @State private var hovering = false

    var body: some View {
        VStack(spacing: 4) {
            Image(nsImage: NSWorkspace.shared.icon(forFile: item.url.path))
                .resizable()
                .frame(width: 44, height: 44)
            Text(item.name)
                .font(.system(size: 10))
                .foregroundStyle(.white.opacity(0.85))
                .lineLimit(2)
                .multilineTextAlignment(.center)
        }
        .frame(width: 76, height: 84)
        .background(RoundedRectangle(cornerRadius: 10, style: .continuous).fill(Color.white.opacity(hovering ? 0.16 : 0.08)))
        .overlay(alignment: .topTrailing) {
            if hovering {
                Button { shelf.remove(item) } label: {
                    Image(systemName: "xmark.circle.fill")
                        .font(.system(size: 14))
                        .foregroundStyle(.white.opacity(0.8))
                }
                .buttonStyle(.plain)
                .padding(3)
            }
        }
        .onHover { hovering = $0 }
        .onTapGesture { NSWorkspace.shared.open(item.url) }
        .onDrag { NSItemProvider(contentsOf: item.url) ?? NSItemProvider() }
        .help(item.url.path)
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
