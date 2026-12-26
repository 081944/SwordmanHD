# SPDX-License-Identifier: GPL-3.0-only
extends "res://tests/test_base.gd"
## 战场辅助面板 (engine/battle/ui/battle_side_panel.gd) 的列表数据: 分组、行动顺序、当前行动单位标记。
## 只测纯逻辑 (rows / camp_of), 不建节点, 不需要原版资源。


func _u(uid: int, name: String, side := 0, npc_ally := false, hp := 10, mp := 5) -> Dictionary:
	return {"uid": uid, "name": name, "side": side, "npc_ally": npc_ally, "hp": hp, "hp_max": 20, "mp": mp, "mp_max": 10, "alive": true}


func test_camp_of_splits_player_ally_enemy():
	eq(BattleSidePanel.camp_of(_u(0, "甲")), 0, "阵营 0 且非友军 = 我方")
	eq(BattleSidePanel.camp_of(_u(1, "乙", 0, true)), 1, "阵营 0 的友军 NPC = 友军")
	eq(BattleSidePanel.camp_of(_u(2, "丙", 1)), 2, "阵营 1 = 敌方")


## 分组顺序 我方 / 友军 / 敌方, 组内按 MAN 下标 (uid), 每组一个表头 (表头只带人数, 文字由界面层按语言取)
func test_rows_grouped_in_action_order():
	var units := [_u(4, "敵乙", 1), _u(2, "友甲", 0, true), _u(3, "我乙"), _u(1, "我甲"), _u(5, "敵甲", 1)]
	var rows: Array = BattleSidePanel.rows(units, -1)
	var shape: Array = rows.map(func(r): return "%d:%s" % [int(r["group"]), String(r.get("name", "head%d" % int(r.get("count", 0))))])
	eq(shape, ["0:head2", "0:我甲", "0:我乙", "1:head1", "1:友甲", "2:head2", "2:敵乙", "2:敵甲"],
		"我方 → 友军 → 敌方, 组内按 uid (敵乙 uid4 排在 敵甲 uid5 前)")


func test_rows_skip_dead_and_mark_actor():
	var units := [_u(0, "甲"), _u(1, "乙"), _u(2, "丙")]
	units[1]["alive"] = false
	var rows: Array = BattleSidePanel.rows(units, 2)
	eq(rows.size(), 3, "表头 + 两个在场单位 (阵亡的不列)")
	var actor: Array = rows.filter(func(r): return bool(r.get("actor", false)))
	eq(actor.size(), 1, "只有一个当前行动单位")
	eq(String(actor[0]["name"]), "丙", "标记的是剧情变量里的当前行动单位")
	eq(int(rows[0]["group"]), 0, "表头在该组第一行")


## 体力上限为 0 时按 1 算 (内容包数据坏了不至于除零)
func test_zero_hp_max_guarded():
	var rows: Array = BattleSidePanel.rows([_u(0, "甲")], -1)
	var unit: Dictionary = rows[1]
	eq(int(unit["hp_max"]), 20, "正常上限")
	rows = BattleSidePanel.rows([{"uid": 0, "name": "甲", "side": 0, "hp": 0, "hp_max": 0}], -1)
	eq(int(rows[1]["hp_max"]), 1, "上限 0 按 1 算")
