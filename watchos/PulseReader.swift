import Foundation
import HealthKit

struct PulseReading {
    let beatsPerMinute: Int
    let measuredAt: Date
}

@MainActor
final class PulseReader {
    private let store = HKHealthStore()

    func readOnce() async throws -> PulseReading? {
        guard HKHealthStore.isHealthDataAvailable(),
              let type = HKQuantityType.quantityType(forIdentifier: .heartRate) else { return nil }

        // Read-only, requested after an explicit tap. HealthKit does not reveal read denial.
        try await store.requestAuthorization(toShare: [], read: [type])
        let now = Date()
        let dateFilter = HKQuery.predicateForSamples(
            withStart: now.addingTimeInterval(-30 * 60), end: now, options: .strictEndDate
        )
        let query = HKSampleQueryDescriptor(
            predicates: [.quantitySample(type: type, predicate: dateFilter)],
            sortDescriptors: [SortDescriptor(\HKQuantitySample.endDate, order: .reverse)],
            limit: 1
        )
        guard let sample = try await query.result(for: store).first,
              PausePlan.isRecentPulse(measuredAt: sample.endDate, now: Date()) else { return nil }

        let bpm = sample.quantity.doubleValue(for: HKUnit.count().unitDivided(by: .minute()))
        guard bpm.isFinite, bpm > 0, bpm < Double(Int.max) else { return nil }
        return PulseReading(beatsPerMinute: Int(bpm.rounded()), measuredAt: sample.endDate)
    }
}
