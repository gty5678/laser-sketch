package com.example.boschlaser.ui

import com.example.boschlaser.shared.command.WallEditStatus
import com.example.boschlaser.shared.editor.WallEditOperation
import com.example.boschlaser.shared.tool.ToolFailure
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class IosErrorMappingTest {
    @Test fun toolFailuresUseSpecificResourceKeys() {
        assertEquals("split_invalid", iosToolFailureKey(ToolFailure.INVALID_SPLIT))
        assertEquals("dimension_invalid_faces", iosToolFailureKey(ToolFailure.INVALID_DIMENSION))
        assertEquals("board_invalid", iosToolFailureKey(ToolFailure.INVALID_BOARD))
        assertEquals("line_invalid", iosToolFailureKey(ToolFailure.INVALID_LINE))
        assertEquals("room_not_enclosed", iosToolFailureKey(ToolFailure.ROOM_NOT_ENCLOSED))
        assertEquals("floor_not_enclosed", iosToolFailureKey(ToolFailure.FLOOR_NOT_ENCLOSED))
    }

    @Test fun wallEditFailuresUseOperationSpecificResourceKeys() {
        assertNull(iosWallEditFailureKey(WallEditStatus.SUCCESS, WallEditOperation.TRIM))
        assertEquals("edit_different_walls", iosWallEditFailureKey(WallEditStatus.SAME_WALL, WallEditOperation.TRIM))
        assertEquals("edit_wall_changed", iosWallEditFailureKey(WallEditStatus.WALL_NOT_FOUND, WallEditOperation.EXTEND))
        assertEquals("trim_parallel", iosWallEditFailureKey(WallEditStatus.PARALLEL, WallEditOperation.TRIM))
        assertEquals("extend_parallel", iosWallEditFailureKey(WallEditStatus.PARALLEL, WallEditOperation.EXTEND))
        assertEquals("perpendicular_parallel", iosWallEditFailureKey(WallEditStatus.PARALLEL, WallEditOperation.PERPENDICULAR))
        assertEquals("extend_already_reaches", iosWallEditFailureKey(WallEditStatus.ALREADY_REACHES, WallEditOperation.EXTEND))
        assertEquals("extend_target_missed", iosWallEditFailureKey(WallEditStatus.TARGET_MISSED, WallEditOperation.EXTEND))
        assertEquals("trim_opening_conflict", iosWallEditFailureKey(WallEditStatus.OPENING_CONFLICT, WallEditOperation.TRIM))
        assertEquals("extend_opening_conflict", iosWallEditFailureKey(WallEditStatus.INVALID_LENGTH, WallEditOperation.EXTEND))
        assertEquals("perpendicular_conflict", iosWallEditFailureKey(WallEditStatus.OPENING_CONFLICT, WallEditOperation.PERPENDICULAR))
    }
}
