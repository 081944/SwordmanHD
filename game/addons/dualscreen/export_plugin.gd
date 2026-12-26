@tool
extends EditorPlugin
## 把副屏 Android 插件 (android/plugins/dualscreen 编出的 AAR) 挂进出包流程的编辑器插件。
## 只在「Use Gradle Build」的 Android 导出里生效; 见 docs 与 Godot 的 v2 Android plugin 说明。

var _export_plugin: AndroidExportPlugin


func _enter_tree() -> void:
	_export_plugin = AndroidExportPlugin.new()
	add_export_plugin(_export_plugin)


func _exit_tree() -> void:
	remove_export_plugin(_export_plugin)
	_export_plugin = null


class AndroidExportPlugin extends EditorExportPlugin:
	## 与 AndroidManifest 里的 org.godotengine.plugin.v2.<名字> 一致
	var plugin_name := "SwordmanDualScreen"

	func _supports_platform(platform: EditorExportPlatform) -> bool:
		return platform is EditorExportPlatformAndroid

	## 返回相对 addons 目录的 AAR 路径 (tools/platform/build_android_plugin.py 编好后放这里)
	func _get_android_libraries(_platform: EditorExportPlatform, _debug: bool) -> PackedStringArray:
		return PackedStringArray(["dualscreen/bin/dualscreen.aar"])

	func _get_name() -> String:
		return plugin_name
