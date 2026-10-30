import XCTest

final class MusicUITests: XCTestCase {
    func testAudiobookOnlyAuthorStaysOutOfMusic() {
        let app = XCUIApplication()
        app.launch()

        XCTAssertTrue(app.buttons["Abandon"].waitForExistence(timeout: 90))
        XCTAssertFalse(app.buttons["Alexandre Dumas"].exists)

        app.buttons["Search"].tap()
        let search = app.textFields["music-search"]
        XCTAssertTrue(search.waitForExistence(timeout: 10))
        search.tap()
        search.typeText("Alexandre Dumas")
        XCTAssertTrue(app.staticTexts["No matches"].waitForExistence(timeout: 30))
        app.buttons["Done"].tap()

        app.buttons["Collection, Music"].tap()
        app.buttons["Audiobooks"].tap()
        XCTAssertTrue(app.buttons["Alexandre Dumas"].waitForExistence(timeout: 30))
    }

    func testQueueMovesAndClearsUpcomingWithoutStopping() {
        let app = XCUIApplication()
        app.launch()

        app.buttons["Library"].tap()
        app.buttons["Albums"].tap()
        let firstAlbum = app.buttons.matching(identifier: "album-tile").firstMatch
        XCTAssertTrue(firstAlbum.waitForExistence(timeout: 30))
        firstAlbum.tap()
        app.buttons["Play album"].tap()
        app.buttons["Open now playing"].tap()
        app.buttons["Open queue"].tap()

        let songs = app.buttons.matching(identifier: "queue-song")
        XCTAssertTrue(songs.firstMatch.waitForExistence(timeout: 10))
        let before = songs.allElementsBoundByIndex.map(\.label)
        XCTAssertGreaterThanOrEqual(before.count, 2)

        app.buttons["Move up \(before[1])"].tap()
        let moved = songs.allElementsBoundByIndex.map(\.label)
        XCTAssertEqual(moved.count, before.count)
        XCTAssertEqual(Array(moved.prefix(2)), [before[1], before[0]])
        XCTAssertEqual(Array(moved.dropFirst(2)), Array(before.dropFirst(2)))

        app.buttons["Clear queue"].tap()
        XCTAssertTrue(app.staticTexts["Nothing else queued."].waitForExistence(timeout: 10))
        XCTAssertEqual(songs.count, 0)
        app.buttons["Done"].tap()
        XCTAssertTrue(app.buttons["Close now playing"].waitForExistence(timeout: 10))
        XCTAssertTrue(app.buttons["Pause"].exists)
    }

    func testPortraitNavigationAndPlayback() {
        let app = XCUIApplication()
        app.launch()

        XCTAssertTrue(app.staticTexts["Your music, where you live."].waitForExistence(timeout: 30))

        app.buttons["Library"].tap()
        XCTAssertTrue(app.buttons["Artists"].waitForExistence(timeout: 10))
        XCTAssertTrue(app.buttons["Albums"].exists)
        XCTAssertTrue(app.buttons["Genres"].exists)

        app.buttons["Albums"].tap()
        XCTAssertTrue(app.staticTexts["Albums"].waitForExistence(timeout: 20))
        let playButton = app.buttons["Play album"]
        let firstAlbum = app.buttons.matching(identifier: "album-tile").firstMatch
        XCTAssertTrue(firstAlbum.waitForExistence(timeout: 30))
        firstAlbum.tap()
        XCTAssertTrue(playButton.waitForExistence(timeout: 30))
        playButton.tap()
        XCTAssertTrue(app.buttons["Open now playing"].waitForExistence(timeout: 10))
        app.buttons["Open now playing"].tap()
        XCTAssertTrue(app.buttons["Close now playing"].waitForExistence(timeout: 10))
        app.buttons["Open queue"].tap()
        XCTAssertTrue(app.staticTexts["Queue"].waitForExistence(timeout: 10))
        app.buttons["Done"].tap()
        app.buttons["Close now playing"].tap()
        XCTAssertTrue(app.buttons["Close now playing"].waitForNonExistence(timeout: 10))

        app.buttons["BackButton"].tap()
        app.buttons["BackButton"].tap()

        app.buttons["Search"].tap()
        let search = app.textFields["music-search"]
        XCTAssertTrue(search.waitForExistence(timeout: 10))
        search.tap()
        search.typeText("Relient")
        XCTAssertTrue(app.staticTexts["Artists"].waitForExistence(timeout: 30))
        app.buttons["Done"].tap()

        app.buttons["Settings"].tap()
        XCTAssertTrue(app.staticTexts["Music servers"].waitForExistence(timeout: 10))

        app.buttons["Collection, Music"].tap()
        app.buttons["Audiobooks"].tap()
        XCTAssertTrue(app.staticTexts["Your stories, where you live."].waitForExistence(timeout: 10))
        app.buttons["Library"].tap()
        XCTAssertTrue(app.buttons["Authors"].waitForExistence(timeout: 10))
        XCTAssertTrue(app.buttons["Audiobooks"].exists)
    }
}
