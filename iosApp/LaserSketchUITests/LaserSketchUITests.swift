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
        let help = button("Help")
        XCTAssertTrue(help.waitForExistence(timeout: timeout), file: file, line: line)
        help.tap()
        let count = app.staticTexts[expected]
        let found = count.waitForExistence(timeout: timeout)
        if button("Cancel").exists { button("Cancel").tap() }
        XCTAssertTrue(found, file: file, line: line)
    }

    private func createSketch() {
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
        field.typeText("iOS regression")
        XCTAssertEqual(field.label, "iOS regression")
        button("Apply").tap()
        XCTAssertTrue(button("Settings").waitForExistence(timeout: 10))
        XCTAssertTrue(app.keyboards.firstMatch.waitForNonExistence(timeout: 5))
    }

    func testRoomLabelCalculatesQuantitiesAndSurvivesReopening() {
        createSketch()
        func point(_ x: CGFloat, _ y: CGFloat) -> XCUICoordinate {
            app.coordinate(withNormalizedOffset: CGVector(dx: x, dy: y))
        }
        func selectRoomTool() {
            let room = button("Room")
            let toolbarY = button("Wall").frame.midY - app.frame.minY
            let corner = app.coordinate(withNormalizedOffset: .zero)
            let start = corner.withOffset(CGVector(dx: app.frame.width * 0.65, dy: toolbarY))
            let finish = corner.withOffset(CGVector(dx: app.frame.width * 0.17, dy: toolbarY))
            for _ in 0..<4 where !room.isHittable {
                start.press(forDuration: 0.1, thenDragTo: finish, withVelocity: .slow, thenHoldForDuration: 0.4)
            }
            XCTAssertTrue(room.isHittable)
            room.tap()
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
        XCTAssertTrue(app.staticTexts["Room properties"].firstMatch.waitForExistence(timeout: 5))
        XCTAssertFalse(button("Apply").exists)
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
        XCTAssertTrue(app.staticTexts["Room properties"].firstMatch.exists)
        let moved = app.screenshot().image.cgImage!
        XCTAssertNotEqual(after.cropping(to: canvas)!.dataProvider!.data! as Data,
                          moved.cropping(to: canvas)!.dataProvider!.data! as Data)
        button("Undo").tap()
        point(0.5, 0.52).tap()
        XCTAssertTrue(app.staticTexts["Room properties"].firstMatch.waitForExistence(timeout: 5))
        let rename = app.textViews.firstMatch
        XCTAssertTrue(rename.waitForExistence(timeout: 5))
        rename.tap()
        rename.typeText(" Study")
        button("Unit").tap()
        app.staticTexts["cm²"].firstMatch.tap()
        XCTAssertTrue(app.staticTexts["m²"].firstMatch.waitForNonExistence(timeout: 5))
        XCTAssertTrue(app.staticTexts["cm²"].firstMatch.exists)
        XCTAssertFalse(app.staticTexts.matching(
            NSPredicate(format: "label MATCHES %@", "[0-9]+[.][0-9]{2} cm²")
        ).firstMatch.exists)
        XCTAssertTrue(app.staticTexts["Room properties"].firstMatch.exists)
        button("Save and close").tap()
        XCTAssertTrue(button("Floor sketch").waitForExistence(timeout: 10))
        button("Floor sketch").tap()
        point(0.5, 0.52).tap()
        XCTAssertTrue(app.staticTexts["Room properties"].firstMatch.waitForExistence(timeout: 5))
        XCTAssertTrue(app.staticTexts["cm²"].firstMatch.waitForExistence(timeout: 5))
        let savedName = app.textViews.firstMatch
        XCTAssertTrue(savedName.waitForExistence(timeout: 5))
        XCTAssertTrue(savedName.label == "Room 1 Study" || (savedName.value as? String) == "Room 1 Study")
        point(0.5, 0.40).tap()
        XCTAssertTrue(button("Delete").waitForExistence(timeout: 5))
        button("Delete").tap()
        assertSketchCounts("Walls: 3 · Openings: 0 · Columns: 0")
        point(0.5, 0.52).tap()
        XCTAssertTrue(app.staticTexts["Room properties"].firstMatch.waitForExistence(timeout: 5))
        let openRoom = XCTAttachment(screenshot: app.screenshot())
        openRoom.name = "Open room label"
        openRoom.lifetime = .keepAlways
        add(openRoom)
        XCTAssertTrue(app.staticTexts["Room boundary changed or overlaps another label."].waitForExistence(timeout: 5))
        button("Undo").tap()
        point(0.5, 0.52).tap()
        XCTAssertTrue(app.staticTexts["Room properties"].firstMatch.waitForExistence(timeout: 5))
        XCTAssertTrue(app.staticTexts["cm²"].firstMatch.waitForExistence(timeout: 5))
    }

    func testToolbarOmitsDecorationPlacement() {
        createSketch()
        XCTAssertTrue(button("Dimension").exists)
        XCTAssertFalse(button("Decorations").exists)
    }

    func testHomeLanguageSwitchAndPersistence() throws {
        createSketch()
        button("Save and close").tap()
        XCTAssertTrue(button("Back").waitForExistence(timeout: 10))
        button("Back").tap()
        XCTAssertTrue(button("New sketch").waitForExistence(timeout: 10))
        let choices = [("简体中文", "设置", "语言", "新建草图"),
                       ("繁體中文", "設定", "語言", "新建草圖"),
                       ("日本語", "設定", "言語", "新規スケッチ"),
                       ("한국어", "설정", "언어", "새 스케치"),
                       ("English", "Settings", "Language", "New sketch")]
        var settings = "Settings"
        var language = "Language"
        for (choice, newSettings, newLanguage, newSketch) in choices {
            button(settings).tap()
            button(language).tap()
            button(choice).tap()
            XCTAssertTrue(button(newSketch).waitForExistence(timeout: 5))
            app.terminate()
            app.launch()
            XCTAssertTrue(button(newSketch).waitForExistence(timeout: 10))
            XCTAssertTrue(app.staticTexts["iOS regression"].exists)
            settings = newSettings
            language = newLanguage
        }
        button(settings).tap()
        button(language).tap()
        button("Follow system").tap()
        XCTAssertTrue(button("New sketch").waitForExistence(timeout: 5))
    }

    func testReturnStairDragCommitsOneUndoablePlacement() {
        createSketch()
        let stair = button("Stair")
        XCTAssertTrue(stair.waitForExistence(timeout: 5))
        if !stair.isHittable {
            let toolbarY = button("Wall").frame.midY - app.frame.minY
            let corner = app.coordinate(withNormalizedOffset: .zero)
            let start = corner.withOffset(CGVector(dx: app.frame.width * 0.65, dy: toolbarY))
            let finish = corner.withOffset(CGVector(dx: app.frame.width * 0.2, dy: toolbarY))
            start.press(forDuration: 0.1, thenDragTo: finish, withVelocity: .slow, thenHoldForDuration: 0.4)
        }
        XCTAssertTrue(stair.isHittable)
        stair.tap()
        let returnStair = app.staticTexts["Return"].firstMatch
        // A tap during toolbar deceleration can stop the scroll without selecting the tool.
        if !returnStair.waitForExistence(timeout: 2) { stair.tap() }
        XCTAssertTrue(returnStair.waitForExistence(timeout: 5))
        returnStair.tap()
        let undo = button("Undo")
        XCTAssertFalse(undo.isEnabled)
        let origin = app.coordinate(withNormalizedOffset: CGVector(dx: 0.14, dy: 0.48))
        let end = app.coordinate(withNormalizedOffset: CGVector(dx: 0.44, dy: 0.48))
        origin.press(forDuration: 0.1, thenDragTo: end)
        XCTAssertTrue(button("Delete").waitForExistence(timeout: 5))
        XCTAssertTrue(undo.isEnabled)
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = "Placed return stair"
        attachment.lifetime = .keepAlways
        add(attachment)
        undo.tap()
        XCTAssertTrue(button("Delete").waitForNonExistence(timeout: 5))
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

        let boxSelect = app.descendants(matching: .any).matching(identifier: "Box Select").firstMatch
        XCTAssertTrue(boxSelect.waitForExistence(timeout: 5))
        let join = button("Join")
        XCTAssertTrue(join.waitForExistence(timeout: 5))
        XCTAssertLessThanOrEqual(boxSelect.frame.maxX, join.frame.minX)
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
        button("Redo").tap()
        button("Finish").tap()
        button("Save and close").tap()
        XCTAssertTrue(button("Floor sketch").waitForExistence(timeout: 10))
        button("Back").tap()
        XCTAssertTrue(app.staticTexts["iOS regression"].waitForExistence(timeout: 10))
        app.terminate()
        app.launch()
        let project = app.staticTexts["iOS regression"]
        XCTAssertTrue(project.waitForExistence(timeout: 10))
        project.tap()
        button("Floor sketch").tap()
        XCTAssertTrue(button("Settings").waitForExistence(timeout: 5))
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

    func testCreationAndDrawingSettingsValidateDrafts() throws {
        createSketch()
        button("Wall").tap()
        button("Thickness (mm)").tap()
        let field = app.textViews.firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: 5))
        field.tap()
        let length = (field.value as? String)?.count ?? 3
        field.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: length) + "0")
        button("Apply").tap()
        XCTAssertTrue(app.staticTexts["Invalid value or geometry conflict. Adjust the value and retry."].waitForExistence(timeout: 5))
        button("Cancel").tap()
        button("Settings").tap()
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
        XCTAssertTrue(button("Share").waitForExistence(timeout: 15))
        let start = app.coordinate(withNormalizedOffset: CGVector(dx: 0.2, dy: 0.36))
        let end = app.coordinate(withNormalizedOffset: CGVector(dx: 0.7, dy: 0.4))
        start.press(forDuration: 0.1, thenDragTo: end)
        XCTAssertTrue(app.descendants(matching: .any)["Annotations: 1"].waitForExistence(timeout: 5))
        button("Text").tap()
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.38)).tap()
        XCTAssertTrue(app.descendants(matching: .any)["Annotations: 2"].waitForExistence(timeout: 5))
        app.buttons["annotation-label-menu"].tap()
        let field = app.textViews.firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: 5))
        field.tap()
        let introduction = app.buttons["Continue"]
        if introduction.waitForExistence(timeout: 2) { introduction.tap() }
        field.typeText("Photo fixture")
        button("Finish").tap()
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
        button("Share").tap()
        XCTAssertTrue(button("Share image").waitForExistence(timeout: 5))
        button("Save to Photos").tap()
        XCTAssertTrue(app.staticTexts["Saved to Photos"].waitForExistence(timeout: 15))
        button("Save and close").tap()
        XCTAssertTrue(button("Photo 1").waitForExistence(timeout: 5))
        app.terminate()
        app.launch()
        let project = app.staticTexts["Photo annotations"]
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
        XCTAssertTrue(app.staticTexts["跨平台样本"].firstMatch.waitForExistence(timeout: 10))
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
        button("Share").tap()
        XCTAssertTrue(button("Export PNG image").waitForExistence(timeout: 5))
        button("Export PNG image").tap()
        XCTAssertTrue(app.cells["Copy"].waitForExistence(timeout: 15))
    }

    func testSketchDxfExportOpensShareSheet() throws {
        createSketch()
        button("Share").tap()
        XCTAssertTrue(button("Export DXF file").waitForExistence(timeout: 5))
        button("Export DXF file").tap()
        XCTAssertTrue(app.cells["Copy"].waitForExistence(timeout: 15))
    }

    func testSimulatorBluetoothScanReportsUnavailable() throws {
        XCTAssertTrue(button("Devices").waitForExistence(timeout: 15))
        button("Devices").tap()
        button("Scan devices").tap()
        XCTAssertTrue(app.staticTexts["Bluetooth is off or unavailable."].firstMatch.waitForExistence(timeout: 15))
    }

    func testMeasurementAndDevicePanelsAreReachableWithoutRequestingBluetooth() throws {
        XCTAssertTrue(button("New sketch").waitForExistence(timeout: 15))
        button("Measurements").tap()
        XCTAssertTrue(app.staticTexts["No measurements"].waitForExistence(timeout: 5))
        XCTAssertFalse(button("Measure").isEnabled)
        button("Devices").tap()
        XCTAssertTrue(button("Scan devices").waitForExistence(timeout: 5))
        XCTAssertTrue(app.staticTexts["Disconnected"].exists)
    }
}
