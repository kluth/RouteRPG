import Foundation

/// A planning reminder, not a judgment about whether it is safe to drive.
public enum PausePlan {
    public static let travelOptions = [45, 60, 90, 120]
    public static let breakOptions = [5, 10, 15, 20]

    public static func deadline(from start: Date, minutes: Int, forBreak: Bool) -> Date {
        let options = forBreak ? breakOptions : travelOptions
        let fallback = forBreak ? 10 : 90
        return start.addingTimeInterval(TimeInterval(options.contains(minutes) ? minutes : fallback) * 60)
    }

    public static func secondsRemaining(until deadline: Date, now: Date) -> Int {
        let seconds = deadline.timeIntervalSince(now)
        guard seconds.isFinite, seconds > 0 else { return 0 }
        return Int(min(ceil(seconds), 24 * 60 * 60))
    }

    /// Passive context only: absent, stale or future samples are not shown.
    public static func isRecentPulse(measuredAt: Date, now: Date) -> Bool {
        let age = now.timeIntervalSince(measuredAt)
        return age >= 0 && age <= 30 * 60
    }
}
