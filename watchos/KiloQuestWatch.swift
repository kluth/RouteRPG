import SwiftUI
import UserNotifications
import WatchKit

@main
struct KiloQuestWatch: App {
    var body: some Scene {
        WindowGroup { PauseHome() }
    }
}

private struct PauseHome: View {
    @AppStorage("kilo.travelMinutes") private var travelMinutes = 90
    @AppStorage("kilo.breakMinutes") private var breakMinutes = 10
    @AppStorage("kilo.deadline") private var deadline: Double = 0
    @AppStorage("kilo.isBreak") private var isBreak = false
    @AppStorage("kilo.alerts") private var alerts = false
    @State private var changingAlerts = false
    @State private var notificationStatus: String?
    @State private var pendingNotification: Task<Void, Never>?

    private static let reminderID = "kiloquest.watch.pause"

    var body: some View {
        NavigationStack {
            List {
                Section {
                    TimelineView(.periodic(from: .now, by: 1)) { tick in
                        timerContent(now: tick.date)
                    }
                    if deadline > 0 {
                        Button(role: .destructive, action: stop) {
                            Text(verbatim: tr("Timer beenden", "End timer"))
                        }
                    }
                }
                Section {
                    Picker(selection: $travelMinutes) {
                        ForEach(PausePlan.travelOptions, id: \.self) { minutes in
                            Text(verbatim: tr("\(minutes) Min.", "\(minutes) min")).tag(minutes)
                        }
                    } label: { Text(verbatim: tr("Fahrintervall", "Travel interval")) }
                    Picker(selection: $breakMinutes) {
                        ForEach(PausePlan.breakOptions, id: \.self) { minutes in
                            Text(verbatim: tr("\(minutes) Min.", "\(minutes) min")).tag(minutes)
                        }
                    } label: { Text(verbatim: tr("Pausendauer", "Break duration")) }
                    Toggle(isOn: $alerts) {
                        Text(verbatim: tr("Erinnerungen", "Reminders"))
                    }
                    .disabled(changingAlerts)
                    .onChange(of: alerts) { _, enabled in updateAlerts(enabled) }
                    if let notificationStatus {
                        Text(verbatim: notificationStatus).font(.footnote)
                    }
                }
                Section {
                    NavigationLink {
                        PulseView()
                    } label: {
                        Label(tr("Puls ansehen", "View pulse"), systemImage: "heart")
                    }
                    Text(verbatim: tr(
                        "Nur im Stand bedienen. Mach bei Müdigkeit sicher Pause, auch vor der Erinnerung.",
                        "Use only when stopped. If tired, take a safe break even before the reminder."
                    )).font(.footnote)
                }
            }
            .navigationTitle("Kilo Quest")
        }
    }

    @ViewBuilder private func timerContent(now: Date) -> some View {
        if deadline > 0 {
            let remaining = PausePlan.secondsRemaining(until: Date(timeIntervalSince1970: deadline), now: now)
            if remaining == 0 {
                Text(verbatim: isBreak ? tr("Geplante Pause vorbei", "Planned break ended") : tr("Pause einplanen", "Plan a break"))
                    .font(.headline)
                if isBreak {
                    Text(verbatim: tr("Das ist keine Freigabe zur Weiterfahrt.", "This does not tell you it is safe to drive."))
                        .font(.footnote)
                }
            } else {
                Text(verbatim: isBreak ? tr("Pause läuft", "Break in progress") : tr("Bis zur geplanten Pause", "Until your planned break"))
                    .font(.footnote)
                Text(verbatim: String(format: "%d:%02d", remaining / 60, remaining % 60))
                    .font(.title2.monospacedDigit())
            }
            if isBreak {
                Button(tr("Neues Fahrintervall", "New travel interval")) { start(forBreak: false) }
            } else {
                Button(tr("Pause starten", "Start break")) { start(forBreak: true) }
            }
        } else {
            Button(tr("Fahrintervall starten", "Start travel interval")) { start(forBreak: false) }
            Button(tr("Pause starten", "Start break")) { start(forBreak: true) }
        }
    }

    private func start(forBreak: Bool) {
        isBreak = forBreak
        deadline = PausePlan.deadline(
            from: .now, minutes: forBreak ? breakMinutes : travelMinutes, forBreak: forBreak
        ).timeIntervalSince1970
        notificationStatus = nil
        queueNotificationIfEnabled()
    }

    private func stop() {
        deadline = 0
        isBreak = false
        queueNotificationIfEnabled()
    }

    private func updateAlerts(_ enabled: Bool) {
        guard enabled else {
            queueNotificationIfEnabled()
            return
        }
        changingAlerts = true
        Task { @MainActor in
            defer { changingAlerts = false }
            do {
                alerts = try await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound])
                if !alerts {
                    notificationStatus = tr("Erinnerungen in den Watch-Einstellungen erlauben.", "Allow notifications in Watch settings.")
                } else {
                    notificationStatus = nil
                    queueNotificationIfEnabled()
                }
            } catch {
                alerts = false
                notificationStatus = tr("Erinnerungen nicht verfügbar.", "Notifications unavailable.")
            }
        }
    }

    private func queueNotificationIfEnabled() {
        pendingNotification?.cancel()
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: [Self.reminderID])
        center.removeDeliveredNotifications(withIdentifiers: [Self.reminderID])
        guard alerts, deadline > Date().timeIntervalSince1970 else { return }
        let content = UNMutableNotificationContent()
        content.title = isBreak ? tr("Geplante Pause vorbei", "Planned break ended") : tr("Zeit für eine Pause", "Time for a break")
        content.body = isBreak
            ? tr("Fahre nur weiter, wenn du dich fit fühlst.", "Only continue if you feel fit to drive.")
            : tr("Halte an einem sicheren Ort an, wenn es möglich ist.", "Stop at a safe place when possible.")
        content.sound = .default
        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: max(1, deadline - Date().timeIntervalSince1970), repeats: false)
        let request = UNNotificationRequest(identifier: Self.reminderID, content: content, trigger: trigger)
        pendingNotification = Task { @MainActor in
            guard !Task.isCancelled else { return }
            do { try await center.add(request) } catch {
                guard !Task.isCancelled else { return }
                notificationStatus = tr("Erinnerung nicht eingerichtet. Der Timer läuft weiter.", "Reminder not scheduled. Your timer is still running.")
            }
        }
    }
}

private struct PulseView: View {
    @Environment(\.scenePhase) private var scenePhase
    @State private var reading: PulseReading?
    @State private var attempted = false
    @State private var loading = false
    @State private var query: Task<Void, Never>?

    var body: some View {
        List {
            Text(verbatim: tr(
                "Auf Wunsch zeigt die Watch einen vorhandenen Health-Pulswert, höchstens 30 Minuten alt. Er ändert den Timer nicht und bewertet keine Fahrtüchtigkeit.",
                "On request, view an existing Health pulse reading up to 30 minutes old. It does not change the timer or assess fitness to drive."
            )).font(.footnote)
            TimelineView(.periodic(from: .now, by: 15)) { tick in
                if let reading, PausePlan.isRecentPulse(measuredAt: reading.measuredAt, now: tick.date) {
                    VStack(alignment: .leading) {
                        Text(verbatim: tr("\(reading.beatsPerMinute) Schläge/min", "\(reading.beatsPerMinute) bpm"))
                            .font(.headline)
                        Text(reading.measuredAt, style: .time)
                            .font(.footnote)
                    }
                } else if attempted && !loading {
                    Text(verbatim: tr("Kein aktueller Pulswert verfügbar.", "No recent pulse reading available."))
                }
            }
            Button(loading ? tr("Lade …", "Loading…") : tr("Einmal abrufen", "Read once")) {
                beginReading()
            }.disabled(loading)
            if attempted || loading {
                Button(tr("Ausblenden", "Hide")) { clearReading() }
            }
        }
        .navigationTitle(tr("Puls", "Pulse"))
        .onDisappear { clearReading() }
        .onChange(of: scenePhase) { _, phase in
            // The HealthKit system prompt can temporarily make the scene inactive.
            if phase == .background { clearReading() }
        }
    }

    private func beginReading() {
        clearReading()
        loading = true
        query = Task { @MainActor in
            let value = try? await PulseReader().readOnce()
            guard !Task.isCancelled else { return }
            reading = value
            attempted = true
            loading = false
        }
    }

    private func clearReading() {
        query?.cancel()
        query = nil
        reading = nil
        attempted = false
        loading = false
    }
}

private func tr(_ de: String, _ en: String) -> String {
    Locale.preferredLanguages.first?.hasPrefix("de") == true ? de : en
}
