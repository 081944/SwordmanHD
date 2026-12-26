# SPDX-License-Identifier: GPL-3.0-only
extends Node
## 双屏机的副屏输出 (Android 插件, 见 android/plugins/dualscreen 与 addons/dualscreen):
## 游戏在主屏, 副屏用 Android Presentation 单独显示战场 HUD, 同一进程、同一份数据。
## 插件只在 Android + Gradle 构建的包里存在; 桌面 / 普通单屏手机 / 没带插件时什么都不做。
## 数据来源就是战场场景的 side_panel_data() (F6 单屏面板用的同一份), 定时推给插件;
## 地图缩略图是原版「地圖」素材 (Misc/MAP_VIE 第 17+关卡号 帧), 换关时渲染成 PNG 推一次。

const SINGLETON := "SwordmanDualScreen"
## 推送间隔 (秒): HUD 是给人看的, 回合 / 体力是秒级变化, 不必每帧
const PUSH_INTERVAL := 0.5

var plugin: Object = null
var _t := 0.0
var _last := ""        # 上次推送的 JSON (没变化就不重复推)
var _map_stage := -2   # 上次推过地图的关卡 (-2 = 还没推过)


func _ready() -> void:
	if not Engine.has_singleton(SINGLETON):
		return
	plugin = Engine.get_singleton(SINGLETON)
	var id: int = plugin.showHud()
	if id < 0:
		plugin = null
		print("副屏 HUD: 这台机器没有副屏")
		return
	print("副屏 HUD: 已显示 (display %d)" % id)


func _process(delta: float) -> void:
	if plugin == null:
		return
	_t += delta
	if _t < PUSH_INTERVAL:
		return
	_t = 0.0
	_push()


## 取当前画面并推给副屏: 战场给战场数据 (含地图缩略图), 其它画面给待机页
func _push() -> void:
	var sc = Game.current
	var d: Dictionary
	if sc != null and is_instance_valid(sc) and sc.has_method("side_panel_data") and sc.ctl != null:
		d = _battle_data(sc)
		var stage := int(d["stage"])
		if _map_stage != stage:
			_map_stage = stage
			_push_map(stage)
	else:
		d = {"mode": "idle", "scene": _scene_label(sc)}
		_map_stage = -2   # 下次进战场 (哪怕是同一关) 重推地图
	var js := JSON.stringify(d)
	if js == _last:
		return
	_last = js
	plugin.setData(js)


## 战场数据: side_panel_data 的字段原样带上 (单位表 / 人数 / 情报 / 回合), 另加画面标识与标题。
## dots 的单位是 Vector2i, JSON 不认识, 这里摊成 [x, y, 阵营]
func _battle_data(sc) -> Dictionary:
	var d: Dictionary = sc.side_panel_data()
	var dots: Array = []
	for dd in d.get("dots", []):
		dots.append([int(dd[0].x), int(dd[0].y), int(dd[1])])
	d["dots"] = dots
	d["title"] = String(d.get("briefing", {}).get("title", ""))
	d["mode"] = "battle"
	return d


## 画面说明 (非战场时副屏显示「待機」); 文字走 UiStrings, 跟着游戏语言走
func _scene_label(sc) -> String:
	if sc == null or not is_instance_valid(sc):
		return UiStrings.t("dual_screen.idle.boot")
	var s = sc.get_script()
	var f := String((s as Script).resource_path).get_file() if s is Script else ""
	match f:
		"title_scene.gd":
			return UiStrings.t("dual_screen.idle.title")
		"rpg_scene.gd":
			return UiStrings.t("dual_screen.idle.town")
		"camp_scene.gd":
			return UiStrings.t("dual_screen.idle.camp")
		"movie_scene.gd":
			return UiStrings.t("dual_screen.idle.movie")
	return UiStrings.t("dual_screen.idle.story")


# ---------------------------------------------------------------- 地图缩略图 (原版素材 -> PNG)

## 把本关的原版地图缩略图渲染成 PNG 交给插件: 帧 = mapview.thumb.frame_base + 关卡号,
## 每个部件按 Assets.used_rect 裁出实际像素贴到帧坐标 (与原版画到面板上的位置一致)
func _push_map(stage: int) -> void:
	var img := map_image(stage)
	if img == null:
		return
	plugin.setMapImage(img.save_png_to_buffer())


## 本关缩略图 (没有这一帧返回 null)。布局参数与 BattleMapView.load_cfg 同源: mapview.panel 的素材 + mapview.thumb 的起始帧
func map_image(stage: int) -> Image:
	var anim := String(UiLayout.sprite("mapview.panel").get("anim", ""))
	if anim == "":
		return null
	var data := Assets.anim(anim)
	var f := int(UiLayout.num("mapview.thumb", "frame_base")) + stage
	var frames: Array = data["frames"]
	if f < 0 or f >= frames.size():
		return null
	var r := UiPanel.frame_rect(anim, f)
	if r.size.x < 1.0 or r.size.y < 1.0:
		return null
	var out := Image.create(int(r.size.x), int(r.size.y), false, Image.FORMAT_RGBA8)
	out.fill(Color(0, 0, 0, 0))
	for p in frames[f]["parts"]:
		if p["tex"] == null:
			continue
		var rel := "%s/%s" % [data["dir"], data["textures"][int(p["tex"])]["file"]]
		if not Assets.exists(rel):
			continue
		var img := Image.load_from_file(Assets.path(rel))
		if img == null:
			continue
		img.convert(Image.FORMAT_RGBA8)
		var used := Assets.used_rect(rel)
		if used.size.x < 1 or used.size.y < 1 or used.size.x > img.get_width() or used.size.y > img.get_height():
			used = Rect2i(Vector2i.ZERO, img.get_size())
		var src := img.get_region(used)
		var at := Vector2i(int(used.position.x + int(p["x"]) - int(r.position.x)), int(used.position.y + int(p["y"]) - int(r.position.y)))
		out.blend_rect(src, Rect2i(Vector2i.ZERO, src.get_size()), at)
	return out
