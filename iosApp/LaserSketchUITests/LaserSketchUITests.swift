import XCTest
import UIKit

final class LaserSketchUITests: XCTestCase {
    private var app: XCUIApplication!

    override func setUpWithError() throws {
        continueAfterFailure = false
        app = XCUIApplication()
        app.launchEnvironment["LASERSKETCH_TEST_ID"] = UUID().uuidString
        app.launchArguments += ["-AppleLanguages", "(en)", "-AppleLocale", "en_US"]
        app.launch()
    }

    private func button(_ text: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label == %@", text)).firstMatch
    }

    private func assertSketchCounts(_ expected: String, timeout: TimeInterval = 5,
                                    file: StaticString = #filePath, line: UInt = #line) {
        let more = button("More actions")
        XCTAssertTrue(more.waitForExistence(timeout: timeout), file: file, line: line)
        more.tap()
        let help = button("Help")
        XCTAssertTrue(help.waitForExistence(timeout: timeout), file: file, line: line)
        help.tap()
        let count = app.staticTexts[expected]
        let found = count.waitForExistence(timeout: timeout)
        if button("Cancel").exists { button("Cancel").tap() }
        XCTAssertTrue(found, file: file, line: line)
    }

    private func openMoreItem(_ label: String) {
        let more = button("More actions")
        XCTAssertTrue(more.waitForExistence(timeout: 5))
        more.tap()
        let item = button(label)
        XCTAssertTrue(item.waitForExistence(timeout: 5))
        item.tap()
    }

    private func openToolsItem(_ label: String) {
        let tools = button("Tools")
        XCTAssertTrue(tools.waitForExistence(timeout: 5))
        tools.tap()
        let item = button(label)
        XCTAssertTrue(item.waitForExistence(timeout: 5))
        item.tap()
    }

    private func openModeMenu() {
        let mode = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "Mode:")).firstMatch
        XCTAssertTrue(mode.waitForExistence(timeout: 5))
        mode.tap()
    }

    private func createSketch(named name: String = "iOS regression") {
        let new = button("New sketch")
        XCTAssertTrue(new.waitForExistence(timeout: 15))
        new.tap()
        let field = app.textViews.firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: 5))
        field.tap()
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 5))
        // A fresh simulator can present Apple's slide-to-type introduction.
        let keyboardIntroduction = app.buttons["Continue"]
        if keyboardIntroduction.waitForExistence(timeout: 2) { keyboardIntroduction.tap() }
        field.typeText(name)
        for _ in 0..<15 where field.label != name { Thread.sleep(forTimeInterval: 0.2) }
        if field.label != name && !button("Apply").isEnabled {
            // A fresh simulator can drop the first keystrokes while its keyboard takes focus; retry only when empty.
            let introduction = app.buttons["Continue"]
            if introduction.waitForExistence(timeout: 1) { introduction.tap() }
            field.tap()
            field.typeText(name)
            for _ in 0..<15 where field.label != name { Thread.sleep(forTimeInterval: 0.2) }
        }
        XCTAssertEqual(field.label, name)
        button("Apply").tap()
        XCTAssertTrue(button("More actions").waitForExistence(timeout: 10))
        XCTAssertTrue(app.keyboards.firstMatch.waitForNonExistence(timeout: 5))
    }

    func testRoomLabelCalculatesQuantitiesAndSurvivesReopening() {
        createSketch()
        func point(_ x: CGFloat, _ y: CGFloat) -> XCUICoordinate {
            app.coordinate(withNormalizedOffset: CGVector(dx: x, dy: y))
        }
        func selectRoomTool() {
            openToolsItem("Room")
            XCTAssertTrue(app.staticTexts["Tap inside an enclosed room to add or edit its label"].waitForExistence(timeout: 5))
            XCTAssertFalse(button("Room quantities").exists)
        }
        button("Wall").tap()
        let corners: [(CGFloat, CGFloat)] = [(0.24, 0.40), (0.74, 0.40), (0.74, 0.63), (0.24, 0.63), (0.24, 0.40)]
        for (x, y) in corners {
            point(x, y).tap()
        }
        assertSketchCounts("Walls: 4 · Openings: 0 · Columns: 0")
        selectRoomTool()
        point(0.5, 0.52).tap()
        XCTAssertFalse(app.textViews.firstMatch.exists)
        let before = app.screenshot().image.cgImage!
        point(0.5, 0.52).tap()
        // An existing labeled room opens with the quick row; the full property form requires explicit Properties.
        XCTAssertTrue(button("Room name").waitForExistence(timeout: 5))
        XCTAssertTrue(button("Unit").exists)
        XCTAssertFalse(button("Apply").exists)
        XCTAssertFalse(app.staticTexts["Room properties"].firstMatch.exists)
        XCTAssertFalse(app.textViews.firstMatch.exists)
        XCTAssertFalse(app.staticTexts.matching(
            NSPredicate(format: "label MATCHES %@", "[0-9]+[.][0-9]{2} m²")
        ).firstMatch.exists)
        XCTAssertTrue(app.staticTexts["m²"].firstMatch.exists)
        let selected = app.screenshot()
        let after = selected.image.cgImage!
        let canvas = CGRect(x: CGFloat(before.width) * 0.23, y: CGFloat(before.height) * 0.39,
                            width: CGFloat(before.width) * 0.52, height: CGFloat(before.height) * 0.25)
        XCTAssertNotEqual(before.cropping(to: canvas)!.dataProvider!.data! as Data,
                          after.cropping(to: canvas)!.dataProvider!.data! as Data)
        let attachment = XCTAttachment(screenshot: selected)
        attachment.name = "Selected room boundary and diagonals"
        attachment.lifetime = .keepAlways
        add(attachment)
        point(0.5, 0.52).press(forDuration: 0.1, thenDragTo: point(0.5, 0.57))
        XCTAssertTrue(button("Room name").exists)
        let moved = app.screenshot().image.cgImage!
        XCTAssertNotEqual(after.cropping(to: canvas)!.dataProvider!.data! as Data,
                          moved.cropping(to: canvas)!.dataProvider!.data! as Data)
        button("Undo").tap()
        point(0.5, 0.52).tap()
        XCTAssertTrue(button("Room name").waitForExistence(timeout: 5))
        // Quick name and unit entries open their own focused editors instead of the live property panel.
        button("Room name").tap()
        let rename = app.textViews.firstMatch
        XCTAssertTrue(rename.waitForExistence(timeout: 5))
        rename.tap()
        rename.typeText(" Study")
        button("Apply").tap()
        XCTAssertTrue(button("Room name").waitForExistence(timeout: 5))
        XCTAssertFalse(app.textViews.firstMatch.exists)
        button("Unit").tap()
        app.staticTexts["cm²"].firstMatch.tap()
        XCTAssertTrue(app.staticTexts["m²"].firstMatch.waitForNonExistence(timeout: 5))
        XCTAssertTrue(app.staticTexts["cm²"].firstMatch.exists)
        XCTAssertFalse(app.staticTexts.matching(
            NSPredicate(format: "label MATCHES %@", "[0-9]+[.][0-9]{2} cm²")
        ).firstMatch.exists)
        XCTAssertFalse(app.staticTexts["Room properties"].firstMatch.exists)
        // Opening details is explicit, and the first back closes details while retaining selection and quick row.
        if !button("Properties").exists { button("More").tap() }
        button("Properties").tap()
        XCTAssertTrue(app.staticTexts["Room properties"].firstMatch.waitForExistence(timeout: 5))
        let roomDetail = XCTAttachment(screenshot: app.screenshot())
        roomDetail.name = "Room details opened from quick row"
        roomDetail.lifetime = .keepAlways
        add(roomDetail)
        // The top back action closes details first and keeps the selected room quick row.
        button("Save and close").tap()
        XCTAssertFalse(app.staticTexts["Room properties"].firstMatch.exists)
        XCTAssertTrue(button("Room name").waitForExistence(timeout: 5))
        button("Save and close").tap()
        XCTAssertTrue(button("Floor sketch").waitForExistence(timeout: 10))
        button("Floor sketch").tap()
        point(0.5, 0.52).tap()
        XCTAssertTrue(button("Room name").waitForExistence(timeout: 5))
        XCTAssertTrue(app.staticTexts["cm²"].firstMatch.waitForExistence(timeout: 5))
        button("Room name").tap()
        let savedName = app.textViews.firstMatch
        XCTAssertTrue(savedName.waitForExistence(timeout: 5))
        XCTAssertTrue(savedName.label == "Room 1 Study" || (savedName.value as? String) == "Room 1 Study")
        button("Cancel").tap()
        point(0.5, 0.40).tap()
        XCTAssertTrue(button("Delete").waitForExistence(timeout: 5))
        button("Delete").tap()
        assertSketchCounts("Walls: 3 · Openings: 0 · Columns: 0")
        point(0.5, 0.52).tap()
        XCTAssertTrue(button("Room name").waitForExistence(timeout: 5))
        let openRoom = XCTAttachment(screenshot: app.screenshot())
        openRoom.name = "Open room label"
        openRoom.lifetime = .keepAlways
        add(openRoom)
        if !button("Properties").exists { button("More").tap() }
        button("Properties").tap()
        XCTAssertTrue(app.staticTexts["Room boundary changed or overlaps another label."].waitForExistence(timeout: 5))
        button("Save and close").tap()
        XCTAssertTrue(button("Room name").waitForExistence(timeout: 5))
        button("Undo").tap()
        point(0.5, 0.52).tap()
        XCTAssertTrue(button("Room name").waitForExistence(timeout: 5))
        XCTAssertTrue(app.staticTexts["cm²"].firstMatch.waitForExistence(timeout: 5))
    }

    func testWallEditingFromTools() {
        createSketch()
        let commands = [
            ("Join two walls", "Tap the side of the first wall to keep"),
            ("Extend or trim to boundary", "Tap the side to keep on the wall to change"),
            ("Rotate wall to perpendicular", "Tap the first wall to keep it fixed"),
            ("Split wall", "Tap a wall to split it in two without deleting it. Finish to exit.")
        ]
        func checkTopMenu() {
            openModeMenu()
            XCTAssertTrue(button("Box Select").waitForExistence(timeout: 4))
            for (name, _) in commands { XCTAssertFalse(button(name).exists) }
            button("Measure").tap()
            button("Select").tap()
        }
        func point(_ x: CGFloat, _ y: CGFloat) -> XCUICoordinate {
            app.coordinate(withNormalizedOffset: CGVector(dx: x, dy: y))
        }
        checkTopMenu()
        for (name, hint) in commands {
            openToolsItem(name)
            XCTAssertTrue(button("Mode: " + name).waitForExistence(timeout: 4))
            XCTAssertTrue(app.staticTexts[hint].waitForExistence(timeout: 4))
            XCTAssertTrue(button("Tools").isSelected)
            XCTAssertFalse(button("Select").isSelected)
            XCTAssertFalse(button("Undo").isEnabled)
            button(name == "Split wall" ? "Finish" : "Exit tool").tap()
        }
        button("Wall").tap()
        checkTopMenu()
        button("Wall").tap()
        point(0.18, 0.48).tap()
        point(0.82, 0.48).tap()
        button("Finish").tap()
        point(0.32, 0.48).tap()
        checkTopMenu()
        button("Wall").tap()
        point(0.36, 0.34).tap()
        point(0.64, 0.62).tap()
        button("Finish").tap()
        assertSketchCounts("Walls: 2 · Openings: 0 · Columns: 0")
        for (name, hint) in commands.dropLast() {
            openToolsItem(name)
            point(0.27, 0.48).tap()
            XCTAssertTrue(app.staticTexts[hint].waitForNonExistence(timeout: 3))
            button("Undo").tap()
            XCTAssertTrue(app.staticTexts[hint].waitForExistence(timeout: 4))
            point(0.27, 0.48).tap()
            point(0.57, 0.55).tap()
            XCTAssertTrue(button("Mode: Select").waitForExistence(timeout: 4))
            button("Undo").tap()
            XCTAssertTrue(button("Redo").isEnabled)
            button("Redo").tap()
            button("Undo").tap()
            assertSketchCounts("Walls: 2 · Openings: 0 · Columns: 0")
        }
        openToolsItem("Split wall")
        point(0.32, 0.48).tap()
        button("Finish").tap()
        assertSketchCounts("Walls: 3 · Openings: 0 · Columns: 0")
        button("Undo").tap()
        assertSketchCounts("Walls: 2 · Openings: 0 · Columns: 0")
        button("Redo").tap()
        button("Save and close").tap()
        XCTAssertTrue(button("Floor sketch").waitForExistence(timeout: 10))
        button("Floor sketch").tap()
        assertSketchCounts("Walls: 3 · Openings: 0 · Columns: 0")
    }

    func testToolbarOmitsDecorationPlacement() {
        createSketch()
        XCTAssertTrue(button("Dimension").exists)
        button("Tools").tap()
        XCTAssertTrue(button("Square column").exists)
        XCTAssertTrue(button("Round column").exists)
        XCTAssertFalse(button("Decorations").exists)
        XCTAssertFalse(button("Decoration").exists)
    }

    private func projectCard(named name: String) -> XCUIElement {
        // The whole card is one accessible open action; its label starts with the localized project name.
        app.descendants(matching: .any)
            .matching(NSPredicate(format: "label == %@ OR label BEGINSWITH %@ OR label BEGINSWITH %@ OR label BEGINSWITH %@",
                                  name, name + ",", name + "\n", name + " "))
            .firstMatch
    }

    func testMultipleProjectsScrollVerticallyAndMenuTargetsStableProject() throws {
        for index in 1...6 {
            let name = "Grid project \(index)"
            createSketch(named: name)
            button("Save and close").tap()
            XCTAssertTrue(button("Back").waitForExistence(timeout: 10))
            button("Back").tap()
            XCTAssertTrue(projectCard(named: name).waitForExistence(timeout: 10))
        }
        // Newest projects sort first; the lazy grid only composes cards near the viewport.
        let oldest = projectCard(named: "Grid project 1")
        for _ in 0..<6 where !oldest.exists { app.swipeUp() }
        XCTAssertTrue(oldest.waitForExistence(timeout: 5))
        XCTAssertTrue(oldest.isHittable)
        // Leaving for a project and returning restores the scrolled grid without jumping to the top.
        oldest.tap()
        XCTAssertTrue(button("Back").waitForExistence(timeout: 10))
        button("Back").tap()
        XCTAssertTrue(oldest.waitForExistence(timeout: 5))
        XCTAssertTrue(oldest.isHittable)

        let menu = app.buttons["More actions for Grid project 1"]
        XCTAssertTrue(menu.waitForExistence(timeout: 5))
        menu.tap()
        XCTAssertTrue(button("Delete").waitForExistence(timeout: 5))
        // Opening the menu and cancelling must not open the card or delete anything.
        button("Delete").tap()
        XCTAssertTrue(app.staticTexts["Delete this project and its photos? This cannot be undone."].waitForExistence(timeout: 5))
        button("Cancel").tap()
        XCTAssertTrue(oldest.waitForExistence(timeout: 5))
        XCTAssertTrue(menu.waitForExistence(timeout: 5))
        let deleteButtons = app.buttons.matching(NSPredicate(format: "label == 'Delete'"))
        menu.tap()
        XCTAssertTrue(button("Delete").waitForExistence(timeout: 5))
        button("Delete").tap()
        XCTAssertTrue(app.staticTexts["Delete this project and its photos? This cannot be undone."].waitForExistence(timeout: 5))
        XCTAssertGreaterThanOrEqual(deleteButtons.count, 1)
        deleteButtons.element(boundBy: deleteButtons.count - 1).tap()
        XCTAssertTrue(oldest.waitForNonExistence(timeout: 10))

        let newest = projectCard(named: "Grid project 6")
        for _ in 0..<8 where !newest.isHittable { app.swipeDown() }
        XCTAssertTrue(newest.waitForExistence(timeout: 5))
        XCTAssertTrue(newest.isHittable)
        XCTAssertTrue(projectCard(named: "Grid project 2").exists || projectCard(named: "Grid project 5").exists)

        // Rename the newest project through its own menu without opening the card.
        let newestMenu = app.buttons["More actions for Grid project 6"]
        XCTAssertTrue(newestMenu.waitForExistence(timeout: 5))
        newestMenu.tap()
        XCTAssertTrue(button("Rename").waitForExistence(timeout: 5))
        button("Rename").tap()
        let renameField = app.textViews.firstMatch
        XCTAssertTrue(renameField.waitForExistence(timeout: 5))
        renameField.coordinate(withNormalizedOffset: CGVector(dx: 0.95, dy: 0.5)).tap()
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 5))
        let introduction = app.buttons["Continue"]
        if introduction.waitForExistence(timeout: 2) { introduction.tap() }
        renameField.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: 18) + "Renamed project 6")
        for _ in 0..<15 where !button("Apply").isEnabled { Thread.sleep(forTimeInterval: 0.2) }
        button("Apply").tap()
        XCTAssertTrue(projectCard(named: "Renamed project 6").waitForExistence(timeout: 10))
        XCTAssertTrue(app.buttons["More actions for Renamed project 6"].waitForExistence(timeout: 10))
    }

    func testEmptyLibraryAndFilteredEmptyStateUseControlNames() throws {
        // A fresh library shows the real empty state, not a fake card or a loading label.
        XCTAssertTrue(app.staticTexts["No projects yet"].waitForExistence(timeout: 15))
        XCTAssertFalse(app.staticTexts["Loading projects…"].exists)
        XCTAssertTrue(button("Import project").waitForExistence(timeout: 5))
        XCTAssertTrue(button("New sketch").exists)
        XCTAssertTrue(button("Add photo").exists)

        let longName = "Long project name 0123456789 0123456789"
        createSketch(named: longName)
        button("Save and close").tap()
        XCTAssertTrue(button("Back").waitForExistence(timeout: 10))
        button("Back").tap()
        XCTAssertTrue(projectCard(named: longName).waitForExistence(timeout: 10))

        // A sketch-only library filtered by Photos explains what is missing and offers one-tap Show all.
        button("Photos").tap()
        XCTAssertTrue(app.staticTexts["No photo annotations"].waitForExistence(timeout: 5))
        XCTAssertFalse(app.staticTexts["No projects yet"].exists)
        let showAll = button("Show all projects")
        XCTAssertTrue(showAll.waitForExistence(timeout: 5))
        showAll.tap()
        XCTAssertTrue(projectCard(named: longName).waitForExistence(timeout: 5))
    }

    func testHomeLanguageSwitchAndPersistence() throws {
        createSketch()
        button("Save and close").tap()
        XCTAssertTrue(button("Back").waitForExistence(timeout: 10))
        button("Back").tap()
        XCTAssertTrue(button("New sketch").waitForExistence(timeout: 10))
        let choices = [("简体中文", "语言", "设置", "新建草图"),
                       ("繁體中文", "語言", "設定", "新建草圖"),
                       ("日本語", "言語", "設定", "新規スケッチ"),
                       ("한국어", "언어", "설정", "새 스케치"),
                       ("English", "Language", "Settings", "New sketch")]
        var language = "Language"
        var settings = "Settings"
        for (choice, newLanguage, newSettings, newSketch) in choices {
            button(settings).tap()
            XCTAssertTrue(button(language).waitForExistence(timeout: 5))
            button(language).tap()
            button(choice).tap()
            XCTAssertTrue(button(newSketch).waitForExistence(timeout: 5))
            app.terminate()
            app.launch()
            XCTAssertTrue(button(newSketch).waitForExistence(timeout: 10))
            XCTAssertTrue(projectCard(named: "iOS regression").exists)
            language = newLanguage
            settings = newSettings
        }
        button(settings).tap()
        button(language).tap()
        button("Follow system").tap()
        XCTAssertTrue(button("New sketch").waitForExistence(timeout: 5))
    }

    func testReturnStairDragCommitsOneUndoablePlacement() {
        createSketch()
        openToolsItem("Stair")
        func clickStairAction(_ label: String) {
            if !button(label).exists {
                let overflow = button("More")
                XCTAssertTrue(overflow.waitForExistence(timeout: 5))
                overflow.tap()
            }
            let item = button(label)
            XCTAssertTrue(item.waitForExistence(timeout: 5))
            item.tap()
        }
        XCTAssertTrue(button("More").waitForExistence(timeout: 5) || button("Return").exists)
        clickStairAction("Return")
        let undo = button("Undo")
        XCTAssertFalse(undo.isEnabled)
        let origin = app.coordinate(withNormalizedOffset: CGVector(dx: 0.14, dy: 0.48))
        let end = app.coordinate(withNormalizedOffset: CGVector(dx: 0.44, dy: 0.48))
        origin.press(forDuration: 0.1, thenDragTo: end)
        // Narrow rows keep secondary stair actions behind More while selection actions stay reachable.
        XCTAssertTrue(button("More").waitForExistence(timeout: 5) || button("Delete").exists)
        XCTAssertTrue(undo.isEnabled)
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = "Placed return stair"
        attachment.lifetime = .keepAlways
        add(attachment)
        undo.tap()
        XCTAssertFalse(undo.isEnabled)
    }

    func testBoxSelectionDirectionAndUndo() {
        createSketch()
        func point(_ x: CGFloat, _ y: CGFloat) -> XCUICoordinate {
            app.coordinate(withNormalizedOffset: CGVector(dx: x, dy: y))
        }
        button("Wall").tap()
        point(0.25, 0.48).tap()
        point(0.75, 0.48).tap()
        button("Finish").tap()
        assertSketchCounts("Walls: 1 · Openings: 0 · Columns: 0")

        openModeMenu()
        let boxSelect = button("Box Select")
        XCTAssertTrue(boxSelect.waitForExistence(timeout: 5))
        boxSelect.tap()
        let left = point(0.40, 0.40)
        let right = point(0.60, 0.56)
        left.press(forDuration: 0.1, thenDragTo: right)
        XCTAssertFalse(button("Delete").exists)

        right.press(forDuration: 0.1, thenDragTo: left)
        XCTAssertTrue(app.staticTexts["Selected: 1"].waitForExistence(timeout: 5))
        button("Delete").tap()
        assertSketchCounts("Walls: 0 · Openings: 0 · Columns: 0")
        button("Undo").tap()
        assertSketchCounts("Walls: 1 · Openings: 0 · Columns: 0")
    }

    func testWallPlacementUndoAndSavedProjectSurvivesRelaunch() throws {
        createSketch()
        button("Wall").tap()
        let origin = app.coordinate(withNormalizedOffset: CGVector(dx: 0.25, dy: 0.48))
        let end = app.coordinate(withNormalizedOffset: CGVector(dx: 0.75, dy: 0.48))
        let before = app.screenshot().image.cgImage!
        origin.tap()
        end.tap()
        let after = app.screenshot().image.cgImage!
        let region = CGRect(x: CGFloat(before.width) * 0.3, y: CGFloat(before.height) * 0.46,
                            width: CGFloat(before.width) * 0.3, height: CGFloat(before.height) * 0.04)
        let oldPixels = before.cropping(to: region)!.dataProvider!.data! as Data
        let newPixels = after.cropping(to: region)!.dataProvider!.data! as Data
        XCTAssertNotEqual(oldPixels, newPixels, "Committed geometry must repaint before navigation or zoom")
        assertSketchCounts("Walls: 1 · Openings: 0 · Columns: 0")
        button("Undo").tap()
        assertSketchCounts("Walls: 0 · Openings: 0 · Columns: 0")
        // The restored wall anchor is an active placement draft, so redo stays blocked until Finish.
        XCTAssertTrue(button("Redo").exists)
        XCTAssertFalse(button("Redo").isEnabled)
        button("Finish").tap()
        XCTAssertTrue(button("Redo").waitForExistence(timeout: 5))
        XCTAssertTrue(button("Redo").isEnabled)
        button("Redo").tap()
        assertSketchCounts("Walls: 1 · Openings: 0 · Columns: 0")
        button("Save and close").tap()
        XCTAssertTrue(button("Floor sketch").waitForExistence(timeout: 10))
        button("Back").tap()
        XCTAssertTrue(projectCard(named: "iOS regression").waitForExistence(timeout: 10))
        app.terminate()
        app.launch()
        let project = projectCard(named: "iOS regression")
        XCTAssertTrue(project.waitForExistence(timeout: 10))
        project.tap()
        button("Floor sketch").tap()
        XCTAssertTrue(button("More actions").waitForExistence(timeout: 5))
        assertSketchCounts("Walls: 1 · Openings: 0 · Columns: 0")
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = "Restored shared sketch"
        attachment.lifetime = .keepAlways
        add(attachment)
    }

    func testDimensionDrivesWallUsingSharedCanvas() throws {
        createSketch()
        button("Wall").tap()
        let toolbarY = button("Wall").frame.midY - app.frame.minY
        let corner = app.coordinate(withNormalizedOffset: .zero)
        let toolbarLeft = corner.withOffset(CGVector(dx: app.frame.width * 0.17, dy: toolbarY))
        let toolbarRight = corner.withOffset(CGVector(dx: app.frame.width * 0.65, dy: toolbarY))
        func selectTool(_ name: String, from start: XCUICoordinate, to end: XCUICoordinate) {
            let tool = button(name)
            for _ in 0..<4 where !tool.isHittable {
                start.press(forDuration: 0.1, thenDragTo: end, withVelocity: .slow, thenHoldForDuration: 0.4)
            }
            XCTAssertTrue(tool.isHittable)
            tool.tap()
            if !tool.isSelected { tool.tap() }
            XCTAssertTrue(tool.isSelected)
        }
        let origin = app.coordinate(withNormalizedOffset: CGVector(dx: 0.25, dy: 0.48))
        let end = app.coordinate(withNormalizedOffset: CGVector(dx: 0.75, dy: 0.48))
        origin.tap(); end.tap()
        selectTool("Dimension", from: toolbarRight, to: toolbarLeft)
        origin.tap(); end.tap()
        let dimension = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.64))
        dimension.tap()
        let previewAttachment = XCTAttachment(screenshot: app.screenshot())
        previewAttachment.name = "Dimension placement"
        previewAttachment.lifetime = .keepAlways
        add(previewAttachment)
        assertSketchCounts("Dimensions: 1")
        selectTool("Select", from: toolbarLeft, to: toolbarRight)
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.48)).tap()
        let beforeDrive = app.screenshot().image.cgImage!
        // Tap the numeric label above the dimension line, not the line itself.
        dimension.withOffset(CGVector(dx: 0, dy: -24)).tap()
        XCTAssertTrue(app.staticTexts["Distance (mm)"].waitForExistence(timeout: 5))
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 5))
        // The shared distance dialog selects its entire initial value on focus.
        app.typeText("800")
        button("Apply").tap()
        let driven = XCTAttachment(screenshot: app.screenshot())
        driven.name = "Drive result"
        driven.lifetime = .keepAlways
        add(driven)
        XCTAssertFalse(app.staticTexts["Invalid value or geometry conflict. Adjust the value and retry."].exists)
        assertSketchCounts("Dimensions: 1")
        let afterDrive = app.screenshot().image.cgImage!
        let edge = CGRect(x: CGFloat(beforeDrive.width) * 0.72, y: CGFloat(beforeDrive.height) * 0.47,
                          width: CGFloat(beforeDrive.width) * 0.03, height: CGFloat(beforeDrive.height) * 0.02)
        XCTAssertNotEqual(beforeDrive.cropping(to: edge)!.dataProvider!.data! as Data,
                          afterDrive.cropping(to: edge)!.dataProvider!.data! as Data,
                          "Driving from 1000 mm to 800 mm must move the actual wall edge")
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = "Dimension driven wall"
        attachment.lifetime = .keepAlways
        add(attachment)
    }

    func testDoorFlipsAreIndependentUndoableAndSurviveRelaunch() {
        createSketch()
        func point(_ x: CGFloat, _ y: CGFloat) -> XCUICoordinate {
            app.coordinate(withNormalizedOffset: CGVector(dx: x, dy: y))
        }
        func clickQuickAction(_ label: String) {
            if !button(label).exists {
                let overflow = button("More")
                XCTAssertTrue(overflow.waitForExistence(timeout: 5))
                overflow.tap()
            }
            let item = button(label)
            XCTAssertTrue(item.waitForExistence(timeout: 5))
            item.tap()
        }
        // After both flips the hinge is on the right jamb and the swing leaf opens upward from the wall.
        func tapFlippedDoorLeaf() {
            let x = 0.75 - (52.5 * 0.2) / app.frame.width
            let y = 0.48 - (300.0 * 0.2) / app.frame.height
            point(x, y).tap()
        }
        button("Wall").tap()
        point(0.25, 0.48).tap()
        point(0.75, 0.48).tap()
        button("Finish").tap()
        button("Door").tap()
        point(0.5, 0.48).tap()
        assertSketchCounts("Walls: 1 · Openings: 1 · Columns: 0")
        button("Select").tap()
        XCTAssertTrue(button("More").waitForExistence(timeout: 5) || button("Flip horizontally").exists)
        // Each flip is its own command; undo twice and redo twice must keep host, width and door type intact.
        clickQuickAction("Flip horizontally")
        clickQuickAction("Flip vertically")
        button("Undo").tap()
        button("Undo").tap()
        button("Redo").tap()
        button("Redo").tap()
        // Undo/redo clears selection; tap the actual flipped door swing leaf again before checking its properties.
        tapFlippedDoorLeaf()
        XCTAssertTrue(button("More").waitForExistence(timeout: 5) || button("Flip horizontally").exists)
        clickQuickAction("Properties")
        XCTAssertTrue(app.staticTexts["Width (mm) 900"].waitForExistence(timeout: 5))
        XCTAssertTrue(button("Single").waitForExistence(timeout: 5))
        // First back closes detail while keeping the door selected; second saves and exits.
        button("Save and close").tap()
        XCTAssertTrue(button("More").waitForExistence(timeout: 5) || button("Flip horizontally").exists)
        button("Save and close").tap()
        XCTAssertTrue(button("Floor sketch").waitForExistence(timeout: 10))
        button("Floor sketch").tap()
        assertSketchCounts("Walls: 1 · Openings: 1 · Columns: 0")
        tapFlippedDoorLeaf()
        XCTAssertTrue(button("More").waitForExistence(timeout: 5) || button("Flip horizontally").exists)
        clickQuickAction("Properties")
        XCTAssertTrue(app.staticTexts["Width (mm) 900"].waitForExistence(timeout: 5))
        XCTAssertTrue(button("Single").waitForExistence(timeout: 5))
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = "Reopened flipped door properties"
        attachment.lifetime = .keepAlways
        add(attachment)
    }

    func testCreationAndDrawingSettingsValidateDrafts() throws {
        createSketch()
        button("Wall").tap()
        button("240 mm").tap()
        let field = app.textViews.firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: 5))
        field.tap()
        let length = (field.value as? String)?.count ?? 3
        field.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: length) + "0")
        button("Apply Thickness (mm)").tap()
        XCTAssertTrue(app.staticTexts["Invalid value or geometry conflict. Adjust the value and retry."].waitForExistence(timeout: 5))
        button("Cancel").tap()
        openMoreItem("Settings")
        let gridLabel = app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", "Grid spacing (mm)")).firstMatch
        XCTAssertTrue(gridLabel.waitForExistence(timeout: 5))
        button("Cancel").tap()
        XCTAssertTrue(button("Save and close").exists)
    }

    func testSystemPhotoPickerAndAnnotationFlow() throws {
        guard Bundle(for: LaserSketchUITests.self).object(forInfoDictionaryKey: "LaserSketchSyntheticPhotoReady") as? String == "1" else {
            throw XCTSkip("Run scripts/test-ios.sh to use an isolated simulator with a synthetic photo.")
        }
        XCTAssertTrue(button("Add photo").waitForExistence(timeout: 15))
        button("Add photo").tap()
        let thumbnail = app.images.matching(identifier: "PXGGridLayout-Info").firstMatch
        XCTAssertTrue(thumbnail.waitForExistence(timeout: 45))
        thumbnail.tap()
        XCTAssertTrue(button("Use original").waitForExistence(timeout: 15))
        button("Use original").tap()
        XCTAssertTrue(button("More").waitForExistence(timeout: 15))
        XCTAssertTrue(button("Select").exists)
        // A new photo starts in Select: a blank-space drag pans the viewport and creates nothing.
        // The photo is top-aligned, so y=0.62 lies on blank canvas below it on every iPhone size.
        let blankStart = app.coordinate(withNormalizedOffset: CGVector(dx: 0.6, dy: 0.62))
        let blankEnd = app.coordinate(withNormalizedOffset: CGVector(dx: 0.7, dy: 0.66))
        blankStart.press(forDuration: 0.1, thenDragTo: blankEnd)
        XCTAssertFalse(app.descendants(matching: .any)["Annotations: 1"].exists)
        button("Dimension").tap()
        // Create the bare dimension across the panned photo's visible area.
        let dimensionStart = app.coordinate(withNormalizedOffset: CGVector(dx: 0.3, dy: 0.25))
        let dimensionEnd = app.coordinate(withNormalizedOffset: CGVector(dx: 0.65, dy: 0.3))
        dimensionStart.press(forDuration: 0.1, thenDragTo: dimensionEnd)
        XCTAssertTrue(app.descendants(matching: .any)["Annotations: 1"].waitForExistence(timeout: 5))
        button("Text").tap()
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.38)).tap()
        XCTAssertTrue(app.descendants(matching: .any)["Annotations: 2"].waitForExistence(timeout: 5))
        button("Properties").tap()
        let field = app.textViews.firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: 5))
        field.tap()
        let introduction = app.buttons["Continue"]
        if introduction.waitForExistence(timeout: 2) { introduction.tap() }
        field.typeText("Photo fixture")
        button("Apply").tap()
        button("Angle").tap()
        for point in [CGVector(dx: 0.2, dy: 0.32), CGVector(dx: 0.4, dy: 0.4), CGVector(dx: 0.6, dy: 0.32)] {
            app.coordinate(withNormalizedOffset: point).tap()
        }
        XCTAssertTrue(app.descendants(matching: .any)["Annotations: 3"].waitForExistence(timeout: 5))
        button("Area").tap()
        for point in [CGVector(dx: 0.2, dy: 0.35), CGVector(dx: 0.4, dy: 0.45), CGVector(dx: 0.6, dy: 0.35)] {
            app.coordinate(withNormalizedOffset: point).tap()
        }
        button("Finish").tap()
        XCTAssertTrue(app.descendants(matching: .any)["Annotations: 4"].waitForExistence(timeout: 5))
        button("Delete").tap()
        XCTAssertTrue(app.descendants(matching: .any)["Annotations: 3"].waitForExistence(timeout: 5))
        button("More").tap()
        XCTAssertTrue(button("Share image").waitForExistence(timeout: 5))
        button("Save to Photos").tap()
        XCTAssertTrue(app.staticTexts["Saved to Photos"].waitForExistence(timeout: 15))
        button("Save and close").tap()
        XCTAssertTrue(button("Photo 1").waitForExistence(timeout: 5))
        app.terminate()
        app.launch()
        let project = projectCard(named: "Photo annotations")
        XCTAssertTrue(project.waitForExistence(timeout: 10))
        project.tap()
        button("Photo 1").tap()
        XCTAssertTrue(app.descendants(matching: .any)["Annotations: 3"].waitForExistence(timeout: 10))
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = "Restored photo annotation"
        attachment.lifetime = .keepAlways
        add(attachment)
    }


    func testImportFromSystemFilePicker() throws {
        guard Bundle(for: LaserSketchUITests.self).object(forInfoDictionaryKey: "LaserSketchSyntheticPhotoReady") as? String == "1" else {
            throw XCTSkip("Run scripts/test-ios.sh to use isolated document fixtures.")
        }
        XCTAssertTrue(button("Import project").waitForExistence(timeout: 15))
        button("Import project").tap()
        _ = app.navigationBars.firstMatch.waitForExistence(timeout: 10)
        app.tabBars.buttons["Browse"].tap()
        app.tabBars.buttons["Browse"].tap()
        let local = app.cells["DOC.sidebar.item.On My iPhone"]
        XCTAssertTrue(local.waitForExistence(timeout: 10))
        local.tap()
        let folder = app.collectionViews.cells.matching(NSPredicate(format: "label BEGINSWITH %@", "LaserSketchTest")).firstMatch
        XCTAssertTrue(folder.waitForExistence(timeout: 10))
        folder.tap()
        let fixture = app.collectionViews.cells.matching(NSPredicate(format: "label BEGINSWITH %@", "CrossPlatformFixture")).firstMatch
        XCTAssertTrue(fixture.waitForExistence(timeout: 10))
        fixture.tap()
        XCTAssertTrue(button("Floor sketch").waitForExistence(timeout: 15))
        XCTAssertTrue(app.staticTexts["跨平台样本"].firstMatch.exists)
        button("Floor sketch").tap()
        assertSketchCounts("Walls: 0 · Openings: 0 · Columns: 0", timeout: 10)
        button("Save and close").tap()
        button("Back").tap()
        app.terminate()
        app.launch()
        XCTAssertTrue(projectCard(named: "跨平台样本").waitForExistence(timeout: 10))
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = "Imported Android project survives restart"
        attachment.lifetime = .keepAlways
        add(attachment)
    }

    func testNativeProjectExchangeSheets() throws {
        createSketch()
        button("Save and close").tap()
        XCTAssertTrue(button("Export project").waitForExistence(timeout: 10))
        button("Export project").tap()
        XCTAssertTrue(app.cells["Copy"].waitForExistence(timeout: 10))
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = "Native project export"
        attachment.lifetime = .keepAlways
        add(attachment)
        XCTAssertTrue(app.cells["Copy"].exists)
    }

    func testSketchPngExportOpensShareSheet() throws {
        createSketch()
        button("Wall").tap()
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.25, dy: 0.48)).tap()
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.75, dy: 0.48)).tap()
        button("Finish").tap()
        openMoreItem("Export PNG image")
        XCTAssertTrue(app.cells["Copy"].waitForExistence(timeout: 15))
    }

    func testSketchDxfExportOpensShareSheet() throws {
        createSketch()
        openMoreItem("Export DXF file")
        XCTAssertTrue(app.cells["Copy"].waitForExistence(timeout: 15))
    }

    func testSimulatorBluetoothScanReportsUnavailable() throws {
        XCTAssertTrue(button("Devices").waitForExistence(timeout: 15))
        button("Devices").tap()
        XCTAssertTrue(button("Scan devices").waitForExistence(timeout: 5))
        button("Close").tap()
        XCTAssertTrue(button("Scan devices").waitForNonExistence(timeout: 5))
        button("Devices").tap()
        XCTAssertTrue(button("Scan devices").waitForExistence(timeout: 5))
        button("Scan devices").tap()
        XCTAssertTrue(app.staticTexts["Bluetooth is off or unavailable."].firstMatch.waitForExistence(timeout: 15))
        if button("OK").waitForExistence(timeout: 2) { button("OK").tap() }
        button("Close").tap()
        XCTAssertTrue(button("Scan devices").waitForNonExistence(timeout: 5))
        button("Devices").tap()
        XCTAssertTrue(button("Scan devices").waitForExistence(timeout: 5))
    }

    func testMeasurementAndDevicePanelsAreReachableWithoutRequestingBluetooth() throws {
        XCTAssertTrue(button("New sketch").waitForExistence(timeout: 15))
        let homeShot = XCTAttachment(screenshot: app.screenshot())
        homeShot.name = "P0 home workbench"
        homeShot.lifetime = .keepAlways
        add(homeShot)
        button("Measurement history").tap()
        XCTAssertTrue(app.staticTexts["No measurements"].waitForExistence(timeout: 5))
        XCTAssertFalse(button("Measure").isEnabled)
        button("Back").tap()
        XCTAssertTrue(app.buttons["Devices"].waitForExistence(timeout: 5))
        app.buttons["Devices"].firstMatch.tap()
        XCTAssertTrue(button("Scan devices").waitForExistence(timeout: 5))
        XCTAssertTrue(app.staticTexts["Disconnected"].exists)
        let sheetShot = XCTAttachment(screenshot: app.screenshot())
        sheetShot.name = "P0 device sheet"
        sheetShot.lifetime = .keepAlways
        add(sheetShot)
        button("Close").tap()
        XCTAssertTrue(button("Scan devices").waitForNonExistence(timeout: 5))

        // Dragging the sheet down only dismisses it; home remains interactive and no failure appears.
        app.buttons["Devices"].firstMatch.tap()
        XCTAssertTrue(button("Scan devices").waitForExistence(timeout: 5))
        let sheetDragStart = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.62))
        let sheetDragEnd = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.98))
        sheetDragStart.press(forDuration: 0.1, thenDragTo: sheetDragEnd)
        XCTAssertTrue(button("Scan devices").waitForNonExistence(timeout: 5))
        XCTAssertTrue(button("New sketch").waitForExistence(timeout: 5))
        XCTAssertFalse(app.staticTexts["Bluetooth is off or unavailable."].exists)
    }
}
