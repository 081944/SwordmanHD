# SPDX-License-Identifier: GPL-3.0-only
extends Node
## 战场辅助面板的热键 (F6): 循环「关 → 地图 + 情报 → 行动顺序 + 敌我总览 → 关」, 面板本体见
## engine/battle/ui/battle_side_panel.gd。为双屏机 (AYN Thor 等) 的副屏做准备: 现在先画在主画面上,
## 副屏输出 (Android Presentation) 接好后只换输出端, 面板内容不动。
## 与快存 (F5 / F9, 见 quick_sl.gd) 一样是组装层的全局热键: 不进按键映射表, 设定面板里没有这一项。

const KEY := KEY_F6


func _ready() -> void:
	process_mode = Node.PROCESS_MODE_ALWAYS
	print("辅助面板: F6 地图+情报 / 行动顺序+敌我总览 (双屏副屏的调试版)")


func _unhandled_input(event: InputEvent) -> void:
	if not (event is InputEventKey) or not event.pressed or event.echo:
		return
	if event.keycode != KEY:
		return
	var sc = Game.current   # 当前场景 (只有战场有辅助面板)
	if sc != null and is_instance_valid(sc) and sc.has_method("toggle_side_panel"):
		sc.toggle_side_panel()
		get_viewport().set_input_as_handled()
