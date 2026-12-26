#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""编副屏 Android 插件 (Godot v2 Android plugin) 的 AAR, 复制到 game/addons/dualscreen/bin/。

插件源码在 game/android/plugins/dualscreen (Android library, 依赖 MavenCentral 上的 org.godotengine:godot):
它把副屏 (AYN Thor 的第二块屏) 用 Android Presentation 画出来, 游戏在主屏照常跑。
出包 (tools/platform/build_android.py) 会自动先跑这一步; 也可以单独跑:

  python tools/platform/build_android_plugin.py          编 AAR 并复制到 addons
  python tools/platform/build_android_plugin.py --clean  先清掉 gradle 产物再编

前提: 已跑过 tools/platform/setup_android.py (JDK/SDK 就绪), 且 game/android/build 里装了 Android 构建模板
(编辑器「项目 > 安装 Android 构建模板」, 或用 tools/platform/setup_android.py)。
第一次编译要联网下 Android Gradle 插件, 之后走本地 gradle 缓存。
"""
import argparse
import os
import shutil
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import _boot  # noqa: E402,F401
import paths  # noqa: E402
import setup_android as SA  # noqa: E402

REPO = paths.REPO
PROJECT = os.path.join(REPO, "game", "android", "plugins", "dualscreen")
AAR_SRC = os.path.join(PROJECT, "build", "outputs", "aar", "dualscreen-release.aar")
AAR_DST = os.path.join(REPO, "game", "addons", "dualscreen", "bin", "dualscreen.aar")


def env_for_gradle(p):
    return dict(os.environ, JAVA_HOME=p["jdk"], ANDROID_HOME=p["sdk"], ANDROID_SDK_ROOT=p["sdk"])


def build(home, clean=False):
    """编 AAR; 返回 AAR 路径。home 是 Android 环境目录 (同 build_android.py 的 --home)"""
    p = SA.paths_of(home)
    gradlew = os.path.join(PROJECT, "gradlew.bat" if os.name == "nt" else "gradlew")
    if not os.path.isfile(gradlew):
        raise SystemExit("找不到 %s (插件工程的 gradle wrapper 不在仓库里?)" % gradlew)
    cmd = [gradlew, "assembleRelease", "--no-daemon", "--console=plain"]
    if clean:
        cmd.insert(1, "clean")
    print("== 编副屏插件 AAR (%s)" % os.path.relpath(PROJECT, REPO), flush=True)
    r = subprocess.run(cmd, cwd=PROJECT, env=env_for_gradle(p))
    if r.returncode != 0 or not os.path.isfile(AAR_SRC):
        raise SystemExit("副屏插件编译失败 (gradle 退出码 %d)" % r.returncode)
    os.makedirs(os.path.dirname(AAR_DST), exist_ok=True)
    shutil.copy2(AAR_SRC, AAR_DST)
    print("  %s  %.1f KB" % (os.path.relpath(AAR_DST, REPO), os.path.getsize(AAR_DST) / 1024))
    return AAR_DST


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--home", default=SA.default_home(), help="Android 环境目录 (缺省 <仓库>/tools/android 或 TDJ_ANDROID_HOME)")
    ap.add_argument("--clean", action="store_true", help="先清 gradle 产物再编")
    a = ap.parse_args()
    build(os.path.abspath(os.path.expanduser(a.home)), a.clean)
    return 0


if __name__ == "__main__":
    sys.exit(main())
