# SPDX-License-Identifier: GPL-3.0-only
class_name BattleSidePanel
extends Node2D
## 战场辅助面板 (给 AYN Thor 这类双屏机的副屏准备的单屏调试版)。
## F6 循环「关 → 第 1 页 地图 → 第 2 页 战场情报 → 第 3 页 行动顺序 + 敌我总览 → 关」。
##   第 1 / 2 页: 原版「地圖」全图 (BattleMapView) 和「战场情报」(BattleBrief), 位置就是原版的位置 (两块面板都是 180x144,
##     320 宽里侧并排放不下, 所以一页一块)。
##   第 3 页: 新做的列表, 按行动顺序 (MAN 下标, 同 rules/status.gd) 分组列在场单位: 我方 / 友军 / 敌军,
##     名字按阵营上色, 后面是体力条与体力/术力数值, 当前行动单位 (剧情变量「当前行动单位」) 前面标 >。
## 数据全由战场场景给 (BattleScene.side_panel_data, 只读), 面板自己不看输入、不改规则。
## 副屏输出 (Android 原生 Presentation) 接好以后只换输出端: 把 _refresh 里的节点画到副屏画布即可, 面板逻辑不动。

## 面板内边距 (原版像素)
const PAD := 2.0
## 列表行高
const ROW_H := 14.0
## 体力条
const BAR_X := 96.0
const BAR_W := 92.0
const BAR_H := 6.0
## 阵营: 0 我方 / 1 友军 / 2 敌方 (与 BattleMapView 的单位标记同序)
const CAMP_KEYS := ["sidepanel.camp.player", "sidepanel.camp.ally", "sidepanel.camp.enemy"]
const CAMP_COLORS := [Color8(120, 190, 255), Color8(140, 230, 150), Color8(255, 120, 120)]
const TEXT_COLOR := Color8(230, 220, 200)
const DIM_COLOR := Color8(150, 145, 135)
const BAR_BG := Color8(40, 36, 32)

## 当前页: 0 = 关, 1 = 地图, 2 = 战场情报, 3 = 行动顺序 + 敌我总览
var page := 0
var _data: Callable   # 取战场当前数据 (BattleScene.side_panel_data)


func _init(data: Callable) -> void:
	_data = data
	visible = false


## F6: 关 → 地图 → 战场情报 → 行动顺序 → 关
func toggle() -> void:
	page = (page + 1) % 4
	visible = page > 0
	_refresh()


## 按当前页重建内容 (数据每次重取: 回合、体力、单位位置都在变)
func _refresh() -> void:
	for c in get_children():
		remove_child(c)
		c.queue_free()
	if page == 0:
		return
	var d: Dictionary = _data.call()
	match page:
		1:
			_build_map(d)
		2:
			_build_brief(d)
		_:
			_build_list(d)


# ---------------------------------------------------------------- 第 1 / 2 页: 原版地图与战场情报

func _build_map(d: Dictionary) -> void:
	add_child(BattleMapView.new(int(d["stage"]), Vector2i(int(d["w"]), int(d["h"])), d["dots"]))
	add_child(_label(UiStrings.t("sidepanel.map_hint", [int(d["turn"])]), Vector2(PAD + 2, 188), 9, DIM_COLOR))


func _build_brief(d: Dictionary) -> void:
	add_child(BattleBrief.new(d["briefing"], d["counts"]))
	add_child(_label(UiStrings.t("sidepanel.map_hint", [int(d["turn"])]), Vector2(PAD + 2, 188), 9, DIM_COLOR))


# ---------------------------------------------------------------- 第 3 页: 行动顺序 + 敌我总览

func _build_list(d: Dictionary) -> void:
	add_child(_label(UiStrings.t("sidepanel.title", [int(d["turn"])]), Vector2(PAD + 2, 3), 12, TEXT_COLOR))
	var y := 20.0
	for r in rows(d["units"], int(d["actor"])):
		if y > 186.0:
			break
		if String(r["kind"]) == "head":
			var col: Color = CAMP_COLORS[int(r["group"])]
			add_child(_label("%s %d" % [UiStrings.t(CAMP_KEYS[int(r["group"])]), int(r["count"])], Vector2(PAD + 2, y), 10, col))
			_bar(Vector2(PAD + 2, y + 11), 200.0, 1.0, 1.0, col.darkened(0.45))
			y += ROW_H
			continue
		_unit_row(r, y)
		y += ROW_H
	add_child(_label(UiStrings.t("sidepanel.hint"), Vector2(PAD + 2, 188), 9, DIM_COLOR))


func _unit_row(r: Dictionary, y: float) -> void:
	var col: Color = CAMP_COLORS[int(r["group"])]
	if bool(r["actor"]):
		add_child(_label(">", Vector2(PAD, y), 10, Color8(255, 230, 120)))
	add_child(_label(String(r["name"]), Vector2(PAD + 12, y), 10, col))
	var hp := float(r["hp"])
	var hp_max := float(r["hp_max"])
	_bar(Vector2(BAR_X, y + 2), BAR_W, BAR_H, 1.0, BAR_BG)
	_bar(Vector2(BAR_X, y + 2), BAR_W, BAR_H, hp / hp_max, col)
	add_child(_label("%d/%d" % [int(hp), int(hp_max)], Vector2(BAR_X + BAR_W + 6, y), 9, TEXT_COLOR))
	add_child(_label(UiStrings.t("sidepanel.mp", [int(r["mp"])]), Vector2(280, y), 9, DIM_COLOR))


func _label(t: String, pos: Vector2, size: float, col: Color) -> UiText:
	var n := UiText.new(t, size, col, pos)
	n.z_index = 1
	return n


## 一根条 (背景或进度): w 为满宽, ratio 为填充比例
func _bar(pos: Vector2, w: float, h: float, ratio: float, col: Color) -> void:
	var r := ColorRect.new()
	r.color = col
	r.position = pos
	r.size = Vector2(w * clampf(ratio, 0.0, 1.0), h)
	r.mouse_filter = Control.MOUSE_FILTER_IGNORE
	add_child(r)


# ---------------------------------------------------------------- 列表数据 (纯逻辑, 测试用)

## 列表行: 按行动顺序 (MAN 下标 uid) 分阵营排, 只列在场单位。
## units: [{uid, name, side, npc_ally, hp, hp_max, mp, mp_max, alive}], actor_uid: 当前行动单位 (没有给 -1)
## 返回 [{kind: "head", group, count} | {kind: "unit", group, uid, name, hp, hp_max, mp, mp_max, actor}]
static func rows(units: Array, actor_uid: int) -> Array:
	var out: Array = []
	for g in CAMP_KEYS.size():
		var pick: Array = units.filter(func(u): return camp_of(u) == g and bool(u.get("alive", true)))
		if pick.is_empty():
			continue
		pick.sort_custom(func(a, b): return int(a["uid"]) < int(b["uid"]))
		out.append({"kind": "head", "group": g, "count": pick.size()})
		for u in pick:
			out.append({
				"kind": "unit", "group": g, "uid": int(u["uid"]), "name": String(u["name"]),
				"hp": int(u.get("hp", 0)), "hp_max": maxi(1, int(u.get("hp_max", 1))),
				"mp": int(u.get("mp", 0)), "mp_max": int(u.get("mp_max", 0)),
				"actor": int(u["uid"]) == actor_uid,
			})
	return out


## 阵营分组: 0 我方 (玩家操作) / 1 友军 NPC / 2 敌方
static func camp_of(u: Dictionary) -> int:
	if int(u.get("side", 0)) == 1:
		return 2
	return 1 if bool(u.get("npc_ally", false)) else 0
