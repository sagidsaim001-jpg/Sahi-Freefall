package com.sajid.freefall.core

data class Param(
    val name: String,
    val type: String,
    val description: String,
    val required: Boolean = false,
    val options: List<String> = emptyList(),
)

data class ToolSpec(val name: String, val description: String, val params: List<Param> = emptyList())

/** Single source of truth for the Gemini function declarations and the local validator. */
object Tools {
    val SCREENS = listOf(
        "settings", "wifi", "bluetooth", "display", "apps", "recents", "notifications", "quick_settings",
        "sound", "battery", "accessibility", "language", "date_time", "location", "network", "hotspot",
        "storage", "installed_apps", "connected_devices", "internet_panel", "volume_panel", "do_not_disturb_access", "modify_settings_access",
    )
    val STREAMS = listOf("media", "ring", "notification", "alarm", "call")
    val VOLUME_ACTIONS = listOf("up", "down", "set", "mute", "unmute")
    val MEDIA_ACTIONS = listOf("play_pause", "play", "pause", "next", "previous", "forward", "rewind")
    val BRIGHTNESS_ACTIONS = listOf("up", "down", "set")
    val EXTRAS = setOf("media_control", "set_torch", "set_brightness", "set_timer", "set_alarm")
    val DIRECTIONS = listOf("up", "down", "left", "right")

    private val elementId = Param("element_id", "STRING", "Element id such as e12 from the latest screen summary", true)
    private val screenId = Param("screen_id", "INTEGER", "screen_id of the summary the element came from", true)
    private val x = Param("x", "INTEGER", "Horizontal screen position, 0..1000", true)
    private val y = Param("y", "INTEGER", "Vertical screen position, 0..1000", true)

    val all: List<ToolSpec> = listOf(
        ToolSpec("launch_app", "Open an installed app by its visible name.", listOf(Param("app_name", "STRING", "App name, e.g. YouTube", true))),
        ToolSpec("get_visible_screen_summary", "Read the current screen: app, screen_id and visible elements."),
        ToolSpec("find_visible_element", "Search the current screen for elements matching a label or role.", listOf(Param("query", "STRING", "Text to look for", true))),
        ToolSpec("tap_element", "Tap one element from the latest screen summary.", listOf(elementId, screenId)),
        ToolSpec(
            "tap_point",
            "Last resort when no element matches: tap a point seen in the screen video. x and y run 0 to 1000 across the screen.",
            listOf(Param("x", "INTEGER", "0..1000", true), Param("y", "INTEGER", "0..1000", true), screenId),
        ),
        ToolSpec(
            "seek_video", "Skip the playing video forward or back, 10 seconds per step, by double-tapping the player. Use for 'aage karo', 'peeche karo', '10 second forward'.",
            listOf(Param("direction", "STRING", "forward or back", true, listOf("forward", "back")), Param("seconds", "INTEGER", "How many seconds, 5..60, default 10")),
        ),
        ToolSpec("move_pointer", "Show and move a non-interactive visual cursor. Coordinates are 0..1000 across the current screen.", listOf(x, y)),
        ToolSpec("click_pointer", "Tap, double-tap, or long-press at a screen point. This uses Android touch gestures, not a hardware mouse.", listOf(x, y, Param("button", "STRING", "left, double, or right (right is approximated by long-press)", true, listOf("left", "double", "right")))),
        ToolSpec("drag_pointer", "Drag from one screen point to another using an Android accessibility gesture.", listOf(Param("from_x", "INTEGER", "0..1000", true), Param("from_y", "INTEGER", "0..1000", true), Param("to_x", "INTEGER", "0..1000", true), Param("to_y", "INTEGER", "0..1000", true))),
        ToolSpec("draw_annotation", "Draw a temporary visible line annotation over the screen. This does not change the underlying app.", listOf(Param("x1", "INTEGER", "0..1000", true), Param("y1", "INTEGER", "0..1000", true), Param("x2", "INTEGER", "0..1000", true), Param("y2", "INTEGER", "0..1000", true), Param("color", "STRING", "Annotation color", options = listOf("yellow", "red", "green", "blue", "white")))),
        ToolSpec("clear_annotations", "Remove SAiM's temporary screen annotations."),
        ToolSpec("press_key", "Use a supported Android accessibility keyboard action. Supported: back, home, tab, enter, select_all, copy, cut, paste.", listOf(Param("key", "STRING", "Supported key/action", true, listOf("back", "home", "tab", "enter", "select_all", "copy", "cut", "paste")))),
        ToolSpec("press_shortcut", "Send an editor shortcut to the currently focused text field through the optional SAiM keyboard. Requires SAiM Keyboard enabled and selected. Supported: select_all, copy, cut, paste, undo, redo, find, save, tab, enter, escape, backspace, delete, left, right, up, down, home, end.", listOf(Param("shortcut", "STRING", "Editor shortcut", true, listOf("select_all", "copy", "cut", "paste", "undo", "redo", "find", "save", "tab", "enter", "escape", "backspace", "delete", "left", "right", "up", "down", "home", "end")))),
        ToolSpec("scroll_screen", "Scroll to see more content in a direction. down shows what is below.", listOf(Param("direction", "STRING", "Direction", true, DIRECTIONS))),
        ToolSpec(
            "type_text",
            "Type ordinary text into a text field. Never passwords, PINs, OTPs or card numbers.",
            listOf(
                Param("text", "STRING", "Text to enter", true),
                Param("element_id", "STRING", "Target field; omit to use the focused field"),
                Param("screen_id", "INTEGER", "screen_id for element_id"),
                Param("submit", "BOOLEAN", "Press the keyboard's enter/search key afterwards"),
            ),
        ),
        ToolSpec("press_back", "Android Back."),
        ToolSpec("press_home", "Go to the Android home screen."),
        ToolSpec("open_accessible_screen", "Open a supported system screen.", listOf(Param("screen", "STRING", "Which screen", true, SCREENS))),
        ToolSpec(
            "set_volume",
            "Change the phone's volume. Works without screen control.",
            listOf(
                Param("action", "STRING", "up, down, set, mute or unmute", true, VOLUME_ACTIONS),
                Param("stream", "STRING", "Which volume; omit for media", options = STREAMS),
                Param("percent", "INTEGER", "0..100, required when action is set"),
            ),
        ),
        ToolSpec("get_volume", "Read the current volume of every stream as a percentage."),
        ToolSpec(
            "clear_text",
            "Empty a text field.",
            listOf(
                Param("element_id", "STRING", "Target field; omit to use the focused field"),
                Param("screen_id", "INTEGER", "screen_id for element_id"),
            ),
        ),
        ToolSpec(
            "media_control", "Control music or video that is playing on the device.",
            listOf(Param("action", "STRING", "What to do", true, MEDIA_ACTIONS)),
        ),
        ToolSpec("set_torch", "Turn the flashlight on or off.", listOf(Param("state", "STRING", "on or off", true, listOf("on", "off")))),
        ToolSpec(
            "set_brightness", "Change screen brightness.",
            listOf(
                Param("action", "STRING", "up, down or set", true, BRIGHTNESS_ACTIONS),
                Param("percent", "INTEGER", "1..100, required when action is set"),
            ),
        ),
        ToolSpec("set_timer", "Start a countdown in the clock app.", listOf(Param("seconds", "INTEGER", "Length in seconds, 1..86400", true))),
        ToolSpec(
            "set_alarm", "Set an alarm in the clock app.",
            listOf(Param("hour", "INTEGER", "0..23", true), Param("minute", "INTEGER", "0..59", true)),
        ),
        ToolSpec("take_screenshot", "Take a screenshot; Android saves it to the gallery."),
        ToolSpec(
            "copy_text",
            "Copy text to the clipboard: either the given text or the text of an element.",
            listOf(
                Param("text", "STRING", "Text to copy"),
                Param("element_id", "STRING", "Element whose text to copy"),
                Param("screen_id", "INTEGER", "screen_id for element_id"),
            ),
        ),
        ToolSpec("long_press_element", "Press and hold an element, for example to select a chat message before deleting it.", listOf(elementId, screenId)),
        ToolSpec("focus_next_field", "Move to the next text field on the screen."),
        ToolSpec("capture_screen_frame", "Send a fresh frame of the shared screen (needs screen sharing)."),
        ToolSpec("get_task_status", "Report queued and recent actions."),
        ToolSpec("stop_current_task", "Cancel all pending actions."),
        ToolSpec("pause_current_task", "Pause action execution."),
        ToolSpec("resume_current_task", "Resume action execution."),
    )

    val byName: Map<String, ToolSpec> = all.associateBy { it.name }

    /** Control tools skip the queue so they work while the queue is busy or paused. */
    val control = setOf("get_task_status", "stop_current_task", "pause_current_task", "resume_current_task")
}
