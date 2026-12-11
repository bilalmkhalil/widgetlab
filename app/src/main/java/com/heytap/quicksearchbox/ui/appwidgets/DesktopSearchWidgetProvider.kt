package com.heytap.quicksearchbox.ui.appwidgets

import com.widgetlab.app.widget.EngineWidgetProvider

/**
 * WidgetLab's one widget type; every design is an instance of it. Nothing to do with OPPO's
 * search widget: the ColorOS 17 launcher gives its live folder blur only to widgets whose
 * provider *class name* is on a built-in list (resource need_blur_background_and_align_widget_array),
 * and it compares the class name alone, not the app. Using that one listed name makes the
 * launcher blur the view tagged "OplusBlurBg" in widget_root_frosted.xml, live, like a folder.
 * That's why the designs can't each have their own widget type: only this name gets the blur.
 *
 * Unofficial: a launcher update can change the list. The class must keep exactly this name.
 */
class DesktopSearchWidgetProvider : EngineWidgetProvider()
