# SPDX-License-Identifier: GPL-3.0-only
extends Node
## 战场快速存读 (F5 快存 / F9 快读): 独立于手动「戰陣存錄」(battle.json)。
## 3 个槽轮换写 <存档目录>/quick_battle1..3.json, 格式与战阵存录相同。
## 默认遵循原版限制: 我方阶段开始、我方尚无人行动时才能快存。
## 改 ALLOW_AFTER_ACTION = true 可测试“行动后也能快存”, 默认关闭。

const SLOTS := 3
const QUICK_MARK_BASE := 100   # PlayLog 标记位号, 避开手动战阵存录的 0
const SAVE_KEY := KEY_F5
const LOAD_KEY := KEY_F9
const CONFIRM_MSEC := 3000
const ALLOW_AFTER_ACTION := false

const BattleSceneScript := preload("res://engine/battle/battle_scene.gd")

var _loading := false
var _confirm_until := 0

func _ready() -> void:
	print("QuickSL: F5 快存 / F9 快读 (3 槽轮换)")

func _unhandled_input(event: InputEvent) -> void:
	if not (event is InputEventKey) or not event.pressed or event.echo:
		return
	if event.keycode == SAVE_KEY:
		_quick_save()
		get_viewport().set_input_as_handled()
	elif event.keycode == LOAD_KEY:
		_quick_load()
		get_viewport().set_input_as_handled()

## 战场中按 F5: 写下一个轮换槽
func _quick_save() -> void:
	var sc = Game.current
	if not _is_battle(sc):
		Game._toast(UiStrings.t("quicksl.save.battle_only"))
		return
	if PlayLog.replaying():
		Game._toast(UiStrings.t("quicksl.save.replay"))
		return
	if not sc.in_player_phase():
		Game._toast(UiStrings.t("quicksl.save.phase"))
		return
	if not ALLOW_AFTER_ACTION and not sc.ctl.rules.can_save_battle():
		Game._toast(UiStrings.t("quicksl.save.acted"))
		return
	var slot: int = (_latest_slot() + 1) % SLOTS
	var snap: Dictionary = sc.snapshot()
	if _write_slot(slot, snap):
		_confirm_until = 0
		Game._toast(UiStrings.t("quicksl.save.ok", [slot + 1, SLOTS, int(snap.get("turn", 1))]))
	else:
		Game._toast(UiStrings.t("quicksl.save.fail"))

## 战场中按 F9: 第一次提示确认, 3 秒内再按一次才读最近一槽
func _quick_load() -> void:
	if _loading:
		return
	var sc = Game.current
	if not _is_battle(sc):
		Game._toast(UiStrings.t("quicksl.load.battle_only"))
		return
	if PlayLog.replaying():
		Game._toast(UiStrings.t("quicksl.load.replay"))
		return
	var slot := _latest_slot()
	if slot < 0:
		Game._toast(UiStrings.t("quicksl.load.none"))
		return
	var inp = sc.ctl.flow.input if sc.ctl != null and sc.ctl.flow != null else null
	if inp == null or inp.busy or (sc.vm != null and sc.vm.running):
		Game._toast(UiStrings.t("quicksl.load.busy"))
		return
	var now := Time.get_ticks_msec()
	if now > _confirm_until:
		_confirm_until = now + CONFIRM_MSEC
		Game._toast(UiStrings.t("quicksl.load.confirm", [slot + 1, SLOTS]))
		return
	_confirm_until = 0
	_loading = true
	var r := _read_slot(slot)
	if not r.ok:
		_loading = false
		if r.error != "":
			Game._toast(r.error)
		return
	Game.battle_resume = r.battle
	await Game.fade_out(0.6)
	Game.goto(Game._battle_scene(Game.state.stage))
	await Game.fade_in(0.6)
	_loading = false
	if r.warning != "":
		Game._toast(r.warning)

func _is_battle(sc) -> bool:
	return sc != null and is_instance_valid(sc) \
		and sc.has_method("snapshot") and sc.has_method("in_player_phase") and sc.has_method("restore")

func _quick_path(slot: int) -> String:
	return GameSaves.base_dir.path_join("quick_battle%d.json" % (slot + 1))

## 最近一次快存槽 (-1 = 还没有)
func _latest_slot() -> int:
	var best := -1
	var best_time := -1
	for i in SLOTS:
		var p := _quick_path(i)
		if SaveFile.exists(p):
			var t := int(FileAccess.get_modified_time(p))
			if t >= best_time:
				best_time = t
				best = i
	return best

## 写一个快存槽; 存档结构与 GameSaves.save_battle 相同, 但路径独立
func _write_slot(slot: int, snapshot: Dictionary) -> bool:
	var game := Game.state.to_dict()
	game["where"] = "camp"
	game["time"] = Time.get_datetime_string_from_system(false, true)
	game["content"] = GameContext.current().content.signature()
	game["engine"] = ContentCompat.ENGINE_VERSION
	game["version"] = SaveFile.VERSION
	var rid := PlayLog.begin_save()
	if rid != "":
		game["replay_id"] = rid
	var p := _quick_path(slot)
	var ok := SaveFile.write_json(p, SaveFile.stamp({"game": game, "battle": snapshot}, "battle", game["content"]))
	if ok:
		PlayLog.note_save("battle", QUICK_MARK_BASE + slot, p)
	return ok

## 读一个快存槽; 返回结构与 GameSaves.load_battle 相同
func _read_slot(slot: int) -> Dictionary:
	var p := _quick_path(slot)
	if not SaveFile.exists(p):
		return {"ok": false, "error": "", "warning": "", "battle": {}}
	var r := SaveFile.load_file(p, "battle")
	if not r.ok:
		return {"ok": false, "error": r.error, "warning": "", "battle": {}}
	var c := GameSaves.check_content(r.data.get("content", r.data["game"].get("content")))
	if c.level == "error":
		return {"ok": false, "error": c.text, "warning": "", "battle": {}}
	var e := GameSaves.range_error(r.data["game"])
	if e != "":
		return {"ok": false, "error": e, "warning": "", "battle": {}}
	e = BattleSceneScript.validate_snapshot(r.data["battle"])
	if e != "":
		return {"ok": false, "error": e, "warning": "", "battle": {}}
	Game.state.apply_dict(r.data["game"])
	PlayLog.note_load("battle", QUICK_MARK_BASE + slot, {"game": r.data["game"], "battle": r.data["battle"]}, p)
	return {"ok": true, "error": "", "warning": c.text, "battle": r.data["battle"]}
