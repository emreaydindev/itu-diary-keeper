import CoreLocation
import XCTest

/// Drives the real app on a simulator. `ui-test.sh` prepares the simulator and runs these.
final class DiaryUITests: XCTestCase {
    private let app = XCUIApplication()
    private let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")

    override func setUp() {
        continueAfterFailure = false
    }

    override func tearDown() {
        if (testRun?.totalFailureCount ?? 0) > 0 {
            shot("failed-\(name.filter { $0.isLetter })")
            print("APP STATE \(app.state.rawValue)")
            print("APP TREE\n\(app.debugDescription)\nEND APP TREE")
        }
    }

    /// Needs a fresh install and the internet, for ITU Helper's course list.
    func testFirstUse() {
        launch("en")
        XCTAssertTrue(find("Start with your program").waitForExistence(timeout: 30))
        shot("start")

        // Import from Kepler leads to the sign-in screen. Nothing is sent to ITU.
        tap("Import from Kepler")
        XCTAssertTrue(find("ITU account").waitForExistence(timeout: 10))
        write("someone", into: "Username")
        XCTAssertTrue(find("Password").isHittable, "the keyboard hides the form")
        shot("sign-in")
        tap("Back")

        tap("Pick by CRN")
        write("BLG 223E", into: "CRN, course code, name or instructor")
        XCTAssertTrue(find("BLG 223E,").waitForExistence(timeout: 60), "no course found")
        shot("crn-picker")
        tap("Add")
        XCTAssertTrue(find("In program").waitForExistence(timeout: 10))
        allow("Allow")
        tap("Back")

        tap("Program")
        XCTAssertTrue(find("BLG 223E").waitForExistence(timeout: 10))
        shot("program")

        tap("Courses")
        tap("BLG 223E")
        XCTAssertTrue(find("Absence rate").waitForExistence(timeout: 10))
        for _ in 0..<4 where !find("Add topics, one per line").isHittable { app.swipeUp() }
        write("Hash tables", into: "Add topics, one per line")
        shot("topic-typing")
        tap("Add")
        XCTAssertTrue(find("0 of 1 studied").waitForExistence(timeout: 10))
        tap("Hash tables")
        XCTAssertTrue(find("1 of 1 studied").waitForExistence(timeout: 10))
        shot("course")
        tap("Back")

        tap("Deadlines")
        tap("New deadline")
        write("Midterm 1", into: "What is it?")
        shot("deadline-typing")
        tap("BLG 223E")
        tap("Save")
        XCTAssertTrue(find("in 7 days").waitForExistence(timeout: 10))
        shot("deadlines")

        tap("Notes")
        tap("New note")
        write("Türev", into: "Title")
        write("Zincir kuralı", into: "Write here")
        shot("note")
        tap("Back")
        // Turkish letters are matched without their marks.
        write("turev", into: "Search notes and course files")
        XCTAssertTrue(find("Türev").waitForExistence(timeout: 10), "search missed the note")
        shot("search")

        // Everything is still there after a restart.
        app.terminate()
        launch("en")
        tap("Deadlines")
        XCTAssertTrue(find("Midterm 1").waitForExistence(timeout: 10))
    }

    /// Turns location check-in on through the app's explanation and the system's own questions.
    func testLocationPermission() {
        launch("en")
        tap("Settings")
        XCTAssertTrue(find("ITU account").waitForExistence(timeout: 10))
        shot("settings")
        app.swipeUp()
        app.switches["Location check-in"].tap()
        XCTAssertTrue(find("Why location all the time?").waitForExistence(timeout: 10))
        shot("location-explanation")
        tap("Continue")
        allow("Allow", optional: true) // Notifications, if no test before this one was asked.
        allow("Allow While Using App")
        allow("Change to Always Allow", optional: true)
        XCTAssertTrue(find("Building positions").waitForExistence(timeout: 30), "check-in stayed off")
        shot("location-on")
        tap("Building positions")
        XCTAssertTrue(find("Estimate").firstMatch.waitForExistence(timeout: 10))
        shot("buildings")
    }

    /// `ui-test.sh` has put the phone at the building of a class whose middle is minutes away.
    func testCheckInAtMidpoint() {
        launch("en")
        XCTAssertTrue(find("Data Structures").waitForExistence(timeout: 30))
        shot("before-check-in")
        sleep(8)
        XCUIDevice.shared.press(.home)
        answerQuestion("Are you in Data Structures?", within: 300, name: "question-midpoint")
    }

    /// The phone is far away, the class's middle has passed. The question may only come on arrival.
    func testCheckInOnLateArrival() {
        launch("en")
        XCTAssertTrue(find("Physics II").waitForExistence(timeout: 30))
        sleep(8)
        XCUIDevice.shared.press(.home)
        XCTAssertFalse(question("Are you in Physics II?").waitForExistence(timeout: 25), "asked while far away")
        XCUIDevice.shared.location = XCUILocation(location: .init(latitude: 41.1060, longitude: 29.0228))
        answerQuestion("Are you in Physics II?", within: 120, name: "question-arrival")
    }

    func testTurkish() {
        launch("tr")
        XCTAssertTrue(find("Fizik").waitForExistence(timeout: 30) || find("Physics II").exists)
        shot("tr-today")
        for tab in ["Program", "Dersler", "Notlar"] {
            tap(tab)
            sleep(1)
            shot("tr-\(tab.lowercased())")
        }
    }

    // MARK: Helpers

    private func launch(_ language: String) {
        app.launchArguments = ["-AppleLanguages", "(\(language))", "-AppleLocale", language == "tr" ? "tr_TR" : "en_US"]
        app.launch()
    }

    /// The most specific element on screen whose label holds the text.
    private func find(_ text: String) -> XCUIElement {
        let all = app.descendants(matching: .any)
        let exact = all.matching(NSPredicate(format: "label == %@", text)).firstMatch
        return exact.exists ? exact : all.matching(NSPredicate(format: "label CONTAINS %@", text)).firstMatch
    }

    private func tap(_ text: String, line: UInt = #line) {
        let deadline = Date().addingTimeInterval(15)
        while !find(text).exists && Date() < deadline { usleep(300_000) }
        let element = find(text)
        XCTAssertTrue(element.exists, "\(text) not on screen", line: line)
        element.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
        usleep(700_000)
    }

    private func write(_ text: String, into hint: String, line: UInt = #line) {
        tap(hint, line: line)
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 10), "no keyboard for \(hint)", line: line)
        app.typeText(text)
        usleep(900_000)
        let typed = app.descendants(matching: .any).matching(NSPredicate(format: "value CONTAINS %@", text)).firstMatch
        XCTAssertTrue(typed.waitForExistence(timeout: 5), "typed \(text), but the field differs", line: line)
    }

    /// Answers a system permission question.
    private func allow(_ button: String, optional: Bool = false, line: UInt = #line) {
        let element = springboard.buttons[button]
        let shown = element.waitForExistence(timeout: optional ? 5 : 20)
        if !optional { XCTAssertTrue(shown, "no \(button) question", line: line) }
        guard shown else { return }
        shot("asked-\(button.lowercased().replacingOccurrences(of: " ", with: "-"))")
        element.tap()
        sleep(1)
    }

    private func question(_ text: String) -> XCUIElement {
        springboard.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", text)).firstMatch
    }

    private func answerQuestion(_ text: String, within seconds: TimeInterval, name: String) {
        let banner = question(text)
        XCTAssertTrue(banner.waitForExistence(timeout: seconds), "never asked: \(text)")
        shot(name)
        banner.press(forDuration: 1.2)
        let yes = springboard.buttons["Yes"].firstMatch
        XCTAssertTrue(yes.waitForExistence(timeout: 10), "no Yes button")
        shot("\(name)-open")
        yes.tap()
        sleep(3)
        app.activate()
        sleep(2)
        shot("\(name)-answered")
    }

    private func shot(_ name: String) {
        guard let folder = ProcessInfo.processInfo.environment["SHOTS"] else { return }
        let image = XCUIScreen.main.screenshot().pngRepresentation
        try? image.write(to: URL(fileURLWithPath: folder).appendingPathComponent("\(name).png"))
    }
}
