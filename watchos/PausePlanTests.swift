import Foundation
import XCTest
@testable import PausePlan

final class PausePlanTests: XCTestCase {
    let start = Date(timeIntervalSince1970: 1_000_000)

    func testUsesChosenTravelAndBreakDurations() {
        XCTAssertEqual(PausePlan.deadline(from: start, minutes: 45, forBreak: false), start.addingTimeInterval(2700))
        XCTAssertEqual(PausePlan.deadline(from: start, minutes: 15, forBreak: true), start.addingTimeInterval(900))
    }

    func testRejectsInvalidDurationsByMode() {
        XCTAssertEqual(PausePlan.deadline(from: start, minutes: 10, forBreak: false), start.addingTimeInterval(5400))
        XCTAssertEqual(PausePlan.deadline(from: start, minutes: 60, forBreak: true), start.addingTimeInterval(600))
    }

    func testCountdownSurvivesElapsedTimeAndNeverGoesNegative() {
        let end = start.addingTimeInterval(90)
        XCTAssertEqual(PausePlan.secondsRemaining(until: end, now: start.addingTimeInterval(89.8)), 1)
        XCTAssertEqual(PausePlan.secondsRemaining(until: end, now: end), 0)
        XCTAssertEqual(PausePlan.secondsRemaining(until: end, now: end.addingTimeInterval(1)), 0)
    }

    func testPulseOnlyShowsRecentNonFutureInformation() {
        XCTAssertTrue(PausePlan.isRecentPulse(measuredAt: start, now: start.addingTimeInterval(1800)))
        XCTAssertFalse(PausePlan.isRecentPulse(measuredAt: start, now: start.addingTimeInterval(1801)))
        XCTAssertFalse(PausePlan.isRecentPulse(measuredAt: start.addingTimeInterval(1), now: start))
    }
}
