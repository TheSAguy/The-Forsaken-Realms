#!/usr/bin/env python3
"""Assemble "The Forsaken Realms" standalone game folder.

One command builds the shippable package (MOD_SCOPE.md #89 part 2):

    python standalone-packaging/build_standalone.py [--zip] [--full]

Inputs:
  - This repo (must be built first:
      mvn -pl forge-gui-mobile-dev -am package -DskipTests
    so forge-gui-mobile-dev/target/ holds the jar-with-dependencies).
  - A stock Forge install of the SAME engine version as the repo (BASE_INSTALL
    below) - used for the launcher exe/cmd shells and the installer-shaped res/
    tree (cardsfolder.zip etc.), which the repo does not contain in that shape.

Output: OUT_DIR/<GAME_NAME>/ - unzip-anywhere game folder. --zip also writes
OUT_DIR/<GAME_NAME>-<version>.zip.

What it does, in order:
  1. Verify the built jar's version matches BASE_INSTALL's jar version.
  2. Copy the include-listed root files + launcher shells from BASE_INSTALL
     (.command for macOS double-click, .sh for a plain shell), renaming each
     to the game's name. The .exe is our launch4j build; the .cmd is written
     from launcher/tfr-launcher.cmd.in (round 1119: javaw, no console).
  3. Copy BASE_INSTALL/res EXCEPT res/adventure - SKIPPED on a fast-path run
     (see below), since this is by far the biggest, slowest step and its
     content is static between TFR-only rounds. Round 946: never the
     Classic-only files (classic_only); a fast-path run removes them instead.
  4. res/adventure gets exactly two entries: common/ (from BASE_INSTALL, also
     skipped on a fast-path run) and the repo's "The Forsaken Realms" plane
     folder (ALWAYS rebuilt fresh - this is the part that actually changes).
  5. Overwrite the jar with the repo-built one (carries the mod engine code).
  6. Overlay the repo's non-adventure res edits (en-US.properties, skins art) -
     the list is DERIVED from git (diff vs the upstream merge base), so future
     rounds' res edits are picked up automatically.
  7. Drop in README.md, CREDITS.md, GAME_GUIDE.md + GAME_GUIDE.html; mirror LICENSE.txt +
     CREDITS.md into the plane folder ("licensing in the mod folder").
  8. Verify: our GameLauncher title marker is inside the shipped jar, the
     update-check kill is present, res/adventure has exactly 2 entries.

Fast path (2026-08-22): steps 3 and 4's common/ copy are skipped whenever the
existing output folder's res/.base_install_version marker already matches the
current BASE_INSTALL's jar name - that static content (tens of thousands of
files) only actually changes on an engine merge, not an ordinary TFR round.
A version mismatch (engine merge happened) forces the full copy automatically
even without --full. --zip release builds always do the full copy regardless
of the flag, since those are rare and matter more than local test iteration
speed. Pass --full to force it anyway (e.g. suspected local corruption).
"""
import argparse
import os
import re
import shutil
import subprocess
import sys
import time
import zipfile

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BASE_INSTALL = r"E:\GAMES\Forge_2"
OUT_DIR = r"C:\TFR\live"
GAME_NAME = "The Forsaken Realms"
PLANE = "The Forsaken Realms"
# Round 698: the log-sharing Discord webhook, outside the repo (never committed - the repo is public).
LOG_SHARE_SECRET = r"C:\TFR\secrets\discord_log_webhook.txt"

# Root files copied verbatim from BASE_INSTALL (everything else is deliberately
# dropped: stock-Forge client, editors, uninstaller, upstream txt files that
# would mislead in a standalone context).
ROOT_INCLUDE = ["LICENSE.txt", "CONTRIBUTORS.txt", "build.txt"]


def classic_only(rel):
    """Round 946 (the user: "If we can remove any files that will make the game smaller due to not having classic let's
    do that also"): stock res files only Classic mode reads. TFR is Adventure only since round 945, so they never ship.
    `rel` is a path under res/ with forward slashes. The evidence per entry is in notes/r946-classic-only-files-audit.md;
    forge-gui-android/pom.xml carries the same list for assets.zip. Remove an entry here to ship it again."""
    parts = rel.split("/")
    if parts[0] in ("puzzle", "tutorial"):              # Classic's Puzzle mode
        return True
    if parts[0] == "music" and len(parts) > 1 and parts[1] in ("menus", "match"):
        return True                                     # the adventure plays adventure/common/music first
    if parts[:2] == ["quest", "world"] and len(parts) > 2 and parts[2] != "worlds.txt":
        return True                                     # Quest worlds' duels/challenges; worlds.txt is read eagerly
    if parts[0] == "conquest" and rel.endswith(".dck"):  # Planar Conquest event decks; the .txt files stay
        return True
    if len(parts) == 2 and parts[0] == "lists" and parts[1].startswith("net-decks-archive-") and parts[1].endswith(".txt"):
        return True                                     # the Classic deck chooser's net deck archives
    return False


def classic_only_ignore(res_root):
    """A shutil.copytree ignore for a copy of `res_root` (round 946): drops classic_only entries."""
    def ignore(d, names):
        rel_dir = os.path.relpath(d, res_root).replace(os.sep, "/")
        prefix = "" if rel_dir == "." else rel_dir + "/"
        return [n for n in names if classic_only(prefix + n)]
    return ignore


def remove_classic_only(res_dir):
    """Round 946: takes classic_only entries out of an existing package (a fast-path run never recopies res/).
    Returns (files, bytes) removed."""
    files = size = 0
    for root, dirs, fs in os.walk(res_dir, topdown=True):
        rel_dir = os.path.relpath(root, res_dir).replace(os.sep, "/")
        prefix = "" if rel_dir == "." else rel_dir + "/"
        for n in list(dirs):
            if classic_only(prefix + n):
                p = os.path.join(root, n)
                for r2, _, f2 in os.walk(p):
                    files += len(f2)
                    size += sum(os.path.getsize(os.path.join(r2, f)) for f in f2)
                rmtree_with_retry(p)
                dirs.remove(n)
        for n in fs:
            if classic_only(prefix + n):
                p = os.path.join(root, n)
                files += 1
                size += os.path.getsize(p)
                os.remove(p)
    return files, size


def fail(msg):
    print(f"ERROR: {msg}")
    sys.exit(1)


def find_jar(folder):
    jars = [f for f in os.listdir(folder)
            if re.fullmatch(r"forge-gui-mobile-dev-.*-jar-with-dependencies\.jar", f)]
    if len(jars) != 1:
        fail(f"expected exactly one mobile-dev jar in {folder}, found {jars}")
    return jars[0]


def assert_jar_is_fresh(built_jar):
    """Refuse to package a jar older than the Java source it was supposedly built from.

    Added 2026-08-30 after a real incident: a Maven build FAILED (a truncated
    checkstyle-result.xml aborted the reactor at forge-ai), the calling shell chain read the
    exit code of a pipeline's last command rather than Maven's and didn't notice, and this
    script then happily packaged the PREVIOUS jar and wrote PACKAGE_OK.txt. The result was a
    confident "safe to play" over a build containing none of that round's code - exactly the
    failure mode the marker exists to prevent.

    The pre-existing in-jar marker checks prove the jar is INTERNALLY consistent; nothing
    proved it was CURRENT. Comparing mtimes catches "compile failed, stale artifact left
    behind" without this script needing to interpret Maven exit codes, which is the case that
    actually bit.

    Deliberately checks .java only, not plane resources: those are copied into the game folder
    by this script rather than compiled into the jar, so a resource edited after the last
    compile is legitimately newer and must not trip the guard.
    """
    jar_mtime = os.path.getmtime(built_jar)
    newest_name, newest_mtime = None, 0.0
    # forge-gui-mobile-dev FIRST, and it was missing entirely until 2026-09-01: it is the module
    # whose `mvn -pl forge-gui-mobile-dev -am package` actually produces this jar, so a round that
    # touched only its sources (the desktop launcher/adapter) could fail to build and still sail
    # past this guard - the precise 2026-08-30 incident the guard exists to prevent.
    for module in ("forge-gui-mobile-dev", "forge-gui-mobile", "forge-gui", "forge-game",
                   "forge-core", "forge-ai"):
        root = os.path.join(REPO, module)
        if not os.path.isdir(root):
            continue
        for dirpath, dirnames, filenames in os.walk(root):
            # Never walk into build output - target/ holds generated sources whose mtimes
            # track the build itself and would make this check meaningless.
            dirnames[:] = [d for d in dirnames if d != "target"]
            for fn in filenames:
                if not fn.endswith(".java"):
                    continue
                p = os.path.join(dirpath, fn)
                try:
                    m = os.path.getmtime(p)
                except OSError:
                    continue
                if m > newest_mtime:
                    newest_name, newest_mtime = p, m

    if newest_name is None:
        print("WARNING: no .java sources found to compare against - skipping freshness check")
        return
    if newest_mtime > jar_mtime:
        fail(
            "STALE JAR - refusing to package.\n"
            f"  jar    : {built_jar}\n"
            f"           {time.strftime('%Y-%m-%d %H:%M:%S', time.localtime(jar_mtime))}\n"
            f"  source : {os.path.relpath(newest_name, REPO)}\n"
            f"           {time.strftime('%Y-%m-%d %H:%M:%S', time.localtime(newest_mtime))}\n"
            f"  Source is {(newest_mtime - jar_mtime) / 60.0:.1f} min newer than the jar, so the\n"
            "  last build almost certainly FAILED and left the previous jar behind.\n"
            "  Re-run:  mvn -pl forge-gui-mobile-dev -am package -DskipTests\n"
            "  Confirm it prints BUILD SUCCESS, then package again.\n"
            "  (The live game folder has NOT been touched - it is still whatever was there before.)"
        )
    print(f"jar freshness OK - jar is newer than every .java source "
          f"(newest: {os.path.relpath(newest_name, REPO)})")


def assert_target_not_in_use(game_dir):
    """Refuse to start if the live game folder is currently in use - i.e. the game is RUNNING.

    Added 2026-08-30 after this bit for real: a package was started while the user was
    playtesting, and died partway with
        PermissionError: [WinError 32] ... used by another process: ...jar
    By then PACKAGE_OK.txt had ALREADY been removed (it is deliberately removed first), so the
    abort left the live folder without its playability marker - the half-rebuilt state the
    marker exists to warn about. The jar itself happened to survive because the lock is what
    blocked the write, but that was luck, not design: a collision a few files earlier would
    have deleted real content out from under a running game (the 2026-08-21 hang incident).

    The probe must test RENAME/DELETE, not write. Verified empirically against a live running
    game: open(path, "a+b") SUCCEEDS on the jar a running JVM has loaded (Java opens it sharing
    read and write), so a write probe reports "not running" and is useless here. What Windows
    actually refuses is unlink/rename, because Java does not share DELETE - which is precisely
    why the real failure surfaced as os.remove(). Renaming to a sibling temp name and back
    exercises the same permission the packaging step needs, scoped to THIS folder - unlike
    scanning for java processes, which would also trip on an unrelated build or IDE.
    """
    if not os.path.isdir(game_dir):
        return  # first ever build - nothing to collide with
    locked = []
    for name in sorted(os.listdir(game_dir)):
        if not name.lower().endswith(".jar"):
            continue
        path = os.path.join(game_dir, name)
        probe = path + ".locktest"
        try:
            os.rename(path, probe)
        except PermissionError:
            locked.append(name)
            continue
        except OSError:
            continue  # anything else (missing, odd perms) is not the case we are guarding
        finally:
            # Always put it back. Restored in `finally` so an unexpected error between the two
            # renames can never leave the live folder with a misnamed jar.
            if os.path.exists(probe):
                try:
                    os.rename(probe, path)
                except OSError:
                    fail(f"could not restore {name} after a lock probe - it is currently named "
                         f"{os.path.basename(probe)} in {game_dir}. Rename it back before retrying.")
    if locked:
        fail(
            "GAME IS RUNNING - refusing to package.\n"
            f"  locked: {', '.join(locked)}\n"
            f"  in    : {game_dir}\n"
            "  Close The Forsaken Realms, then run this again.\n"
            "  Nothing has been touched - the live folder is exactly as it was, PACKAGE_OK.txt\n"
            "  included, so the running game is unaffected and still safe to keep playing."
        )


def git_overlay_list():
    """Files under forge-gui/res that the mod changed vs upstream and that the plane copy does
    NOT already carry - i.e. everything inside the *stock* asset tree that we overwrite.

    Two bugs fixed here on 2026-08-31, both found the same way: a UI edit
    (res/adventure/common/ui/items.json, nudging the clipped shop-name label down) reported
    "Package OK" and was simply not in the shipped folder.

    1. The old exclusion dropped ALL of forge-gui/res/adventure/, but the static tree this
       overlay exists to patch is "res minus adventure, PLUS adventure/common" (see --full's own
       help text). So a change under adventure/common fell through both nets at once: skipped by
       the stock-res copy because the tree "matches the current base install", and skipped by the
       overlay because it lived under adventure/. Only the per-plane folders are copied wholesale
       elsewhere, so only those should be excluded.

    2. The old diff was `mb..HEAD`, which sees only COMMITTED changes. Packaging a round before
       committing it therefore shipped the previous round's version of every res file with no
       warning - the same class of silent-staleness the jar freshness check already guards
       against for Java. Diffing merge-base against the WORKING TREE (no HEAD) covers committed
       and uncommitted alike, and untracked files are unioned in separately since `git diff`
       never lists them.
    """
    mb = subprocess.check_output(
        ["git", "merge-base", "HEAD", "upstream/master"], cwd=REPO, text=True).strip()
    out = subprocess.check_output(
        ["git", "-c", "core.quotepath=off", "diff", "--name-only", mb, "--", "forge-gui/res"],
        cwd=REPO, text=True, encoding="utf-8")
    untracked = subprocess.check_output(
        ["git", "-c", "core.quotepath=off", "ls-files", "--others", "--exclude-standard",
         "--", "forge-gui/res"],
        cwd=REPO, text=True, encoding="utf-8")

    def wanted(f):
        if not f:
            return False
        if not f.startswith("forge-gui/res/adventure/"):
            # ordinary stock res (languages, skins, ...), except round 946's Classic-only files
            return not classic_only(f[len("forge-gui/res/"):])
        # Inside adventure/: keep common/ (part of the static tree), drop the plane folders,
        # which step 3 copies wholesale from the repo every single run.
        return f.startswith("forge-gui/res/adventure/common/")

    files = []
    for f in out.splitlines() + untracked.splitlines() + base_gap_files(mb):
        f = f.strip()
        if wanted(f) and f not in files:
            files.append(f)
    return sorted(files)


def base_gap_files(merge_base):
    """Round 688 (the user, on v1.22 waiting for Forge to publish the daily that matched the repo's merge: "Can you grab
    the change from Github now?"): stock res files upstream changed AFTER the snapshot BASE_INSTALL was built from, up to
    the commit the repo is merged to. Unchanged by the mod, they fell outside the overlay above and shipped at the
    installed snapshot's version. BASE_INSTALL/build.txt is the installer's build time in UTC; the upstream commit just
    before it is the snapshot's source. A loose card file overrides cardsfolder.zip's (CardStorageReader reads the files
    first and keeps the first copy of a name - the default, non-lazy load). Empty when the install matches the merge."""
    stamp = read_base_build_stamp()
    if not stamp:
        return []
    try:
        base = subprocess.check_output(
            ["git", "rev-list", "-1", "--before=" + stamp + " +0000", merge_base],
            cwd=REPO, text=True).strip()
    except subprocess.CalledProcessError:
        return []
    if not base or base == merge_base:
        return []
    gap = subprocess.check_output(
        ["git", "-c", "core.quotepath=off", "diff", "--name-only", base, merge_base, "--", "forge-gui/res"],
        cwd=REPO, text=True, encoding="utf-8").split("\n")
    gap = [f for f in gap if f.strip()]
    print(f"BASE_INSTALL ({stamp}) was built from upstream {base[:11]}; the repo is merged to {merge_base[:11]} - "
          f"{len(gap)} upstream res file(s) in between ship in the overlay")
    return gap


def read_base_build_stamp():
    """BASE_INSTALL/build.txt is the stock installer's build timestamp (e.g. '2026-09-01 18:24:43')
    and is the only thing that distinguishes one 2.0.15-SNAPSHOT install from the next. Missing
    file -> empty stamp, which still forces a full copy the first time this marker format is seen."""
    path = os.path.join(BASE_INSTALL, "build.txt")
    if not os.path.exists(path):
        return ""
    return open(path, encoding="utf-8", errors="replace").read().strip()


def rmtree_with_retry(path, attempts=40, delay=1.0):
    """shutil.rmtree that survives Windows' delayed directory-handle release.

    2026-09-06 (round 128, second occurrence): removing the previous package off the F: USB
    drive died with `OSError [WinError 145] The directory is not empty` on
    res/conquest/planes/Regatha/Regatha - Windows had already deleted that directory's children
    but had not released their handles by the time rmtree called os.rmdir on the parent. The
    same race was hit once before (2026-09-02) and cleared by hand with a retry loop; doing it
    by hand each time is how a half-deleted live folder gets left behind, since the traceback
    aborts the run AFTER the old package is already partly gone. rmtree is idempotent here -
    whatever it managed to delete stays deleted - so simply calling it again until the tree is
    gone is both safe and sufficient.
    """
    for attempt in range(attempts):
        try:
            shutil.rmtree(path)
            return
        except OSError as e:
            if not os.path.exists(path):
                return  # someone else finished the job (or the last pass actually succeeded)
            if attempt == attempts - 1:
                raise
            print(f"  rmtree retry {attempt + 1}/{attempts} after {type(e).__name__}: {e}")
            time.sleep(delay)


TFR_CMD_TEMPLATE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "launcher", "tfr-launcher.cmd.in")


def tfr_cmd_launcher(jar_name):
    """Round 1119: TFR's Windows .cmd, from launcher/tfr-launcher.cmd.in. Stock's forge-adventure.cmd gives only its
    launch line's JVM options and jar name. Fails the package when stock's launch line is not found, names another
    jar, or the result is not the javaw launcher - so a stock rewrite is noticed, never silently shipped."""
    stock = open(os.path.join(BASE_INSTALL, "forge-adventure.cmd"), encoding="utf-8", errors="ignore").read()
    lines = re.findall(r"^[ \t]*java[ \t]+(-\S.*?)[ \t]+-jar[ \t]+\"?([^\"\r\n]+?)\"?[ \t]*$", stock, re.M)
    if len(lines) != 1:
        fail(f"stock forge-adventure.cmd: expected one 'java <options> -jar <jar>' launch line, found {len(lines)} - "
             "check what stock changed and update standalone-packaging/launcher/tfr-launcher.cmd.in")
    jvm_args, stock_jar = lines[0]
    if stock_jar != jar_name:
        fail(f"stock forge-adventure.cmd launches {stock_jar}, the package ships {jar_name}")
    text = open(TFR_CMD_TEMPLATE, encoding="utf-8").read()
    text = text.replace("@JVM_ARGS@", jvm_args).replace("@JAR@", jar_name)
    if "@" in text.replace("@echo off", "") or f'start "" javaw {jvm_args} -jar "{jar_name}"' not in text:
        fail("tfr-launcher.cmd.in did not fill in to a 'start \"\" javaw' launcher")
    return text


def main():
    global OUT_DIR
    ap = argparse.ArgumentParser()
    ap.add_argument("--zip", action="store_true", help="also write a release zip")
    ap.add_argument("--out", default=None,
                     help="assemble into this folder instead of OUT_DIR (round 119: lets a release zip be built "
                          "while the live folder is being played - the lock probe and PACKAGE_OK marker then apply "
                          "to the alternate folder, the live game is never touched)")
    ap.add_argument("--full", action="store_true",
                     help="force a full rebuild of the static stock-asset tree (res minus "
                          "adventure, plus adventure/common) even if it looks current - use "
                          "after pointing BASE_INSTALL at a new engine version. A --zip release "
                          "build always does this automatically regardless of the flag.")
    ap.add_argument("--allow-base-mismatch", action="store_true",
                     help="package even if BASE_INSTALL's build.txt daily differs from the plane's "
                          "engineBuildVersion daily (normally an abort - see the check in main)")
    args = ap.parse_args()
    if args.out:
        OUT_DIR = os.path.abspath(args.out)
        os.makedirs(OUT_DIR, exist_ok=True)
        print(f"output folder overridden: {OUT_DIR}")

    jar_name = find_jar(os.path.join(BASE_INSTALL))
    # 2026-09-02 (round 86, review finding): the jar-NAME check below cannot tell one 2.0.15 daily
    # snapshot from another, so a BASE_INSTALL reinstalled at a different daily than the repo's
    # merge point would be accepted and its res tree shipped under the other engine. The plane's
    # config.json records the merged snapshot as engineBuildVersion "<ver>-SNAPSHOT-MM.DD"; the
    # base install's build.txt starts "YYYY-MM-DD". They must agree (override: --allow-base-mismatch).
    base_build_stamp = read_base_build_stamp()
    cfg_path = os.path.join(REPO, "forge-gui", "res", "adventure", PLANE, "config.json")
    m_engine = re.search(r'"engineBuildVersion"\s*:\s*"[^"]*-(\d\d)\.(\d\d)"',
                         open(cfg_path, encoding="utf-8").read()) if os.path.exists(cfg_path) else None
    m_stamp = re.match(r"\d{4}-(\d\d)-(\d\d)", base_build_stamp)
    if m_engine and m_stamp and m_engine.groups() != m_stamp.groups():
        msg = (f"BASE_INSTALL build.txt says {base_build_stamp!r} but the plane's engineBuildVersion "
               f"is the {m_engine.group(1)}.{m_engine.group(2)} daily - reinstall E:/GAMES/Forge_2 at the "
               "snapshot the repo was merged to (or merge the repo to the installed one)")
        if args.allow_base_mismatch:
            print("WARNING: " + msg + " - continuing because --allow-base-mismatch was given")
        else:
            fail(msg)
    # Launcher shells are read later, after the live folder has been emptied; make sure they exist
    # NOW so a missing one cannot strand the folder half-rebuilt without its PACKAGE_OK marker.
    for f in ["forge-adventure.cmd", "forge-adventure.command", "forge-adventure.sh"] + ROOT_INCLUDE:
        if not os.path.exists(os.path.join(BASE_INSTALL, f)):
            fail(f"{f} missing from BASE_INSTALL - refusing before touching the live folder")
    cmd_text = tfr_cmd_launcher(jar_name)  # round 1119: refuse a changed stock launch line before touching the folder
    built_jar_dir = os.path.join(REPO, "forge-gui-mobile-dev", "target")
    if not os.path.isdir(built_jar_dir):
        fail("repo not built - run: mvn -pl forge-gui-mobile-dev -am package -DskipTests")
    built_jar = os.path.join(built_jar_dir, find_jar(built_jar_dir))
    if os.path.basename(built_jar) != jar_name:
        fail(f"version mismatch: built {os.path.basename(built_jar)} vs base install {jar_name} - "
             "the launcher shells target the base install's jar name exactly")
    # Ordered deliberately BEFORE the PACKAGE_OK marker is removed and before anything is
    # copied or deleted: a stale-jar abort must leave the existing live folder completely
    # untouched and still playable, not half-rebuilt with its marker stripped.
    assert_jar_is_fresh(built_jar)

    game_dir = os.path.join(OUT_DIR, GAME_NAME)
    # Also before the marker comes off, for the same reason as the freshness check above.
    assert_target_not_in_use(game_dir)
    # PACKAGE_OK.txt is the playability contract (2026-08-21 incident: the user launched the
    # game from this folder while a rebuild's slow rmtree was mid-deletion - stock splash, then
    # a hang as files vanished underneath it). Removed FIRST, written LAST: the folder is only
    # safe to run when the marker exists.
    ok_marker = os.path.join(game_dir, "PACKAGE_OK.txt")
    if os.path.exists(ok_marker):
        os.remove(ok_marker)

    # Fast-path (2026-08-22): everything under res/ EXCEPT adventure/<plane>, plus
    # adventure/common, comes straight from BASE_INSTALL and only actually changes when that
    # points at a new engine version (rare, deliberate) - not on an ordinary TFR-only round.
    # Recopying it (tens of thousands of files, the step this script itself calls "the big one")
    # on every local test build was pure waste. version_marker records which BASE_INSTALL jar
    # the static tree currently on disk was copied from; a mismatch (engine merge happened) or
    # a --zip release build always forces the full copy - --full is only needed to force-refresh
    # otherwise (e.g. suspected corruption).
    static_res_dir = os.path.join(game_dir, "res")
    version_marker = os.path.join(static_res_dir, ".base_install_version")
    # 2026-09-02: the marker is jar name PLUS BASE_INSTALL's build.txt stamp. Every 2.0.15
    # daily snapshot ships the SAME jar filename, so a jar-name-only marker could not tell a
    # freshly reinstalled Forge_2 (09.01) from the previous one (08.26) and would silently keep
    # the old snapshot's cardsfolder/editions/skins on the fast path. The engine-update
    # workflow reinstalls Forge_2 at a new snapshot precisely when those static assets change.
    marker_value = jar_name + "|" + base_build_stamp
    have_current_static = (
        os.path.isdir(os.path.join(static_res_dir, "adventure", "common"))
        and os.path.exists(version_marker)
        and open(version_marker, encoding="utf-8").read().strip() == marker_value
    )
    if not have_current_static and os.path.exists(version_marker):
        print(f"static-asset marker mismatch (on disk: {open(version_marker, encoding='utf-8').read().strip()!r}, "
              f"base install now: {marker_value!r}) - forcing the full stock-asset copy")
    full_rebuild = args.full or args.zip or not have_current_static

    if full_rebuild:
        if os.path.exists(game_dir):
            print(f"removing previous package at {game_dir}")
            rmtree_with_retry(game_dir)
        # Windows: rmtree returns before the directory handle is fully released, so an
        # immediate makedirs can get WinError 5 - retry briefly.
        for attempt in range(30):
            try:
                os.makedirs(game_dir)
                break
            except (PermissionError, FileExistsError):
                if attempt == 29:
                    raise
                time.sleep(1)
    else:
        print("static asset tree matches the current base install - skipping the stock-res "
              "copy (pass --full to force it, or it happens automatically after an engine merge)")
        # Only clear what actually changes every round: the plane folder and any old jar(s).
        # res/<static>/ and res/adventure/common are left untouched.
        plane_dir = os.path.join(static_res_dir, "adventure", PLANE)
        if os.path.isdir(plane_dir):
            shutil.rmtree(plane_dir)
        for f in os.listdir(game_dir):
            if re.fullmatch(r"forge-gui-mobile-dev-.*-jar-with-dependencies\.jar", f):
                os.remove(os.path.join(game_dir, f))

    # 2. root files + launchers
    for f in ROOT_INCLUDE:
        shutil.copy2(os.path.join(BASE_INSTALL, f), game_dir)
    # the exe comes from OUR build (launch4j in forge-gui-mobile-dev's package phase) - it
    # carries the TFR icon from src/main/config/forge-adventure.ico, unlike the stock exe
    repo_exe = os.path.join(built_jar_dir, "forge-adventure.exe")
    if not os.path.exists(repo_exe):
        fail("forge-adventure.exe missing from target/ - run the package (not just compile) goal")
    shutil.copy2(repo_exe, os.path.join(game_dir, f"{GAME_NAME}.exe"))
    # Round 1119: the .cmd is TFR's own (launcher/tfr-launcher.cmd.in), not a copy of stock's
    # forge-adventure.cmd - it starts the game with `start "" javaw` so the console closes at once
    # (a click in a classic console blocks every log write and freezes the game; closing it killed
    # the game). Only stock's JVM options and jar name are taken, from its one launch line, so new
    # stock options still ship; an engine merge or a new BASE_INSTALL cannot bring the old file back.
    open(os.path.join(game_dir, f"{GAME_NAME}.cmd"), "w", encoding="utf-8",
         newline="\r\n").write(cmd_text)
    # macOS/Linux launchers (2026-08-22 fix - a macOS user reported the .cmd "isn't booting,"
    # correctly: .cmd is a Windows batch file and can never run there. BASE_INSTALL already ships
    # working cross-platform launchers (forge-adventure.command for macOS double-click,
    # forge-adventure.sh for a plain shell) that this script simply never copied - Windows was the
    # only platform actually getting a launcher in the shipped zip. Same copy+rename pattern as
    # .cmd above; .command/.sh need the executable bit set explicitly (git/zip don't reliably
    # preserve it, and shutil.copy2 alone doesn't add it if the source lacks it either).
    for src_name, dst_suffix in ((".command", ".command"), (".sh", ".sh")):
        src = os.path.join(BASE_INSTALL, f"forge-adventure{src_name}")
        if not os.path.exists(src):
            fail(f"forge-adventure{src_name} missing from BASE_INSTALL - expected alongside forge-adventure.cmd")
        text = open(src, encoding="utf-8", errors="ignore").read()
        dst = os.path.join(game_dir, f"{GAME_NAME}{dst_suffix}")
        open(dst, "w", encoding="utf-8", newline="\n").write(text)
        os.chmod(dst, 0o755)

    adv = os.path.join(game_dir, "res", "adventure")
    if full_rebuild:
        # 3. res minus adventure
        print("copying res/ from base install (this is the big one)...")
        # round 946: and without the Classic-only files (classic_only)
        base_res = os.path.join(BASE_INSTALL, "res")
        skip_classic = classic_only_ignore(base_res)
        shutil.copytree(base_res, os.path.join(game_dir, "res"),
                        ignore=lambda d, names: (["adventure"] if os.path.samefile(d, base_res) else [])
                        + skip_classic(d, names))
        # 4a. adventure/common (static, part of the base install)
        os.makedirs(adv)
        shutil.copytree(os.path.join(BASE_INSTALL, "res", "adventure", "common"),
                        os.path.join(adv, "common"))
        with open(version_marker, "w", encoding="utf-8") as vm:
            vm.write(marker_value)
    else:
        # round 946: a fast-path package kept an older copy's Classic-only files - take them out (a no-op once gone)
        gone_files, gone_bytes = remove_classic_only(static_res_dir)
        if gone_files:
            print(f"removed {gone_files} Classic-only file(s), {gone_bytes / 1024 / 1024:.1f} MB (round 946)")
    # 4b. adventure/<plane> (changes every round - always fresh)
    # Round 220: tool backups never ship. The plane folder is copied wholesale, and a stray backup
    # written beside a data file by one of the dev-tools landed in the player's install twice
    # (round 211's quests.json.r211.bak, round 219's buildings.png.spritebak). .gitignore keeps them
    # out of the repo; this keeps a working-tree copy out of the package as well, and names each
    # one it skips so the overlay list still tells the story.
    backup_patterns = ("*.bak", "*.spritebak", "*.orig", "*~")
    ignore_backups = shutil.ignore_patterns(*backup_patterns)
    plane_src = os.path.join(REPO, "forge-gui", "res", "adventure", PLANE)
    for root, _dirs, files in os.walk(plane_src):
        for name in sorted(ignore_backups(root, files)):
            print("  skipping backup file (not packaged): "
                  + os.path.relpath(os.path.join(root, name), plane_src))
    print("copying the plane folder from the repo...")
    shutil.copytree(plane_src, os.path.join(adv, PLANE), ignore=ignore_backups)

    # 4b. Round 698: the Discord webhook for log sharing (util/LogShare) - kept out of git (the repo is public), read
    # from LOG_SHARE_SECRET and written only into the packaged plane folder. No file: the game builds without sharing.
    share_target = os.path.join(adv, PLANE, "log_share.txt")
    if os.path.isfile(LOG_SHARE_SECRET):
        with open(LOG_SHARE_SECRET, encoding="utf-8") as fh:
            url = fh.read().strip()
        if url.startswith("https://discord.com/api/webhooks/") or url.startswith("https://discordapp.com/api/webhooks/"):
            with open(share_target, "w", encoding="utf-8", newline="\n") as fh:
                fh.write(url + "\n")
            print("log sharing: webhook written into the package (from " + LOG_SHARE_SECRET + ")")
        else:
            print("WARNING: " + LOG_SHARE_SECRET + " does not hold a Discord webhook URL - log sharing is OFF in this build")
    else:
        print("WARNING: " + LOG_SHARE_SECRET + " is missing - log sharing is OFF in this build")

    # 5. our jar
    print("copying the built jar...")
    shutil.copy2(built_jar, os.path.join(game_dir, jar_name))

    # 6. non-adventure res overlay, derived from git
    # 2026-08-22 review fix: this list only ever ADDS/refreshes files - a fast-path run (which
    # skips steps 3/4's full stock-res recopy) had no way to undo a PREVIOUS round's overlay once
    # that round's repo edit got reverted, so the stale, already-reverted content stayed in
    # game_dir/res indefinitely on local test builds (release --zip builds were never affected -
    # those always force full_rebuild, which recopies res from BASE_INSTALL fresh regardless).
    # Fixed by persisting the overlay list itself; anything in last round's list but not this
    # round's gets its pristine BASE_INSTALL copy restored before the current list is (re)applied.
    overlay_manifest = os.path.join(game_dir, "res", ".overlay_manifest.txt")
    previous_overlay = []
    if os.path.exists(overlay_manifest):
        with open(overlay_manifest, encoding="utf-8") as mf:
            previous_overlay = [line.strip() for line in mf if line.strip()]

    overlay = git_overlay_list()
    for rel in previous_overlay:
        if rel in overlay or classic_only(os.path.relpath(rel, "forge-gui/res").replace(os.sep, "/")):
            continue  # round 946: a Classic-only file is not restored either
        base_src = os.path.join(BASE_INSTALL, "res", os.path.relpath(rel, "forge-gui/res"))
        dst = os.path.join(game_dir, "res", os.path.relpath(rel, "forge-gui/res"))
        if os.path.exists(base_src):
            shutil.copy2(base_src, dst)
            print(f"  overlay reverted (no longer in repo diff): {rel}")

    for rel in overlay:
        src = os.path.join(REPO, rel)
        dst = os.path.join(game_dir, "res", os.path.relpath(rel, "forge-gui/res"))
        if not os.path.exists(src):
            print(f"  overlay skip (deleted in repo): {rel}")
            continue
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        shutil.copy2(src, dst)
    print(f"overlaid {len(overlay)} repo res file(s): {overlay}")
    with open(overlay_manifest, "w", encoding="utf-8") as mf:
        mf.write("\n".join(overlay))

    # 7. docs
    here = os.path.dirname(os.path.abspath(__file__))
    shutil.copy2(os.path.join(here, "README.md"), game_dir)
    shutil.copy2(os.path.join(here, "CREDITS.md"), game_dir)
    # round 498: the LPC licenses want every part's author and license listed - the per-enemy list CREDITS.md points to
    lpc_credits = os.path.join(here, "CREDITS_LPC.md")
    if os.path.exists(lpc_credits):
        shutil.copy2(lpc_credits, game_dir)
    guide = os.path.join(adv, PLANE, "GUIDE.md")
    if os.path.exists(guide):
        shutil.copy2(guide, os.path.join(game_dir, "GAME_GUIDE.md"))
        # round 178: the guide's pictures sit next to it, in guide/ (same relative path as in the plane folder)
        guide_pics = os.path.join(adv, PLANE, "guide")
        if os.path.isdir(guide_pics):
            shutil.copytree(guide_pics, os.path.join(game_dir, "guide"), dirs_exist_ok=True)
    # round 386: the guide and the FAQ are one document now (GUIDE.md, "Game Guide & FAQ"), with an HTML twin made by
    # dev-tools/guide_html.py - GAME_GUIDE.html at the game root, beside its guide/ pictures. The welcome page's Guide
    # button opens the plane folder's copy. A FAQ.md left at the root by an older package is removed.
    guide_html = os.path.join(adv, PLANE, "GUIDE.html")
    if os.path.exists(guide_html):
        shutil.copy2(guide_html, os.path.join(game_dir, "GAME_GUIDE.html"))
    old_faq = os.path.join(game_dir, "FAQ.md")
    if os.path.exists(old_faq):
        os.remove(old_faq)
    shutil.copy2(os.path.join(BASE_INSTALL, "LICENSE.txt"), os.path.join(adv, PLANE))
    shutil.copy2(os.path.join(here, "CREDITS.md"), os.path.join(adv, PLANE))
    if os.path.exists(lpc_credits):  # round 498: mirrored with CREDITS.md
        shutil.copy2(lpc_credits, os.path.join(adv, PLANE))

    # 8. verify
    errors = []
    with zipfile.ZipFile(os.path.join(game_dir, jar_name)) as z:
        gl = z.read("forge/app/GameLauncher.class")
        if b"The Forsaken Realms (v." not in gl:  # round 755 (follow-up): the title is "(v.<version>)" since round 755
            errors.append("shipped jar's GameLauncher lacks the standalone title - wrong/stale jar?")
        pp = z.read("forge/localinstance/properties/ForgeProfileProperties.class")
        if b"ForsakenRealms" not in pp:
            errors.append("shipped jar lacks the ForsakenRealms data-dir rebrand")
    entries = sorted(os.listdir(adv))
    if entries != sorted(["common", PLANE]):
        errors.append(f"res/adventure should hold exactly common + the plane, has: {entries}")
    if errors:
        for e in errors:
            print("VERIFY FAIL:", e)
        sys.exit(1)

    total = sum(os.path.getsize(os.path.join(r, f))
                for r, _, fs in os.walk(game_dir) for f in fs)
    with open(ok_marker, "w", encoding="utf-8") as mk:
        mk.write("Package verified complete. Safe to play from this folder.\n")
    print(f"\nPackage OK: {game_dir}  ({total / 1024 / 1024:.0f} MB)")

    if args.zip:
        # Name the release zip by the GAME's version (config.json modVersion), not the Forge
        # engine version - players downloading "v1.00" were confused by a "2.0.15" filename.
        version = "dev"
        try:
            cfg = open(os.path.join(REPO, "forge-gui", "res", "adventure", PLANE, "config.json"),
                       encoding="utf-8").read()
            mv = re.search(r'"modVersion"\s*:\s*"([^"]+)"', cfg)
            if mv:
                version = "v" + mv.group(1)
        except OSError:
            pass
        zpath = os.path.join(OUT_DIR, f"{GAME_NAME.replace(' ', '-')}-{version}.zip")
        print(f"zipping to {zpath} ...")
        with zipfile.ZipFile(zpath, "w", zipfile.ZIP_DEFLATED) as z:
            for r, _, fs in os.walk(game_dir):
                for f in fs:
                    p = os.path.join(r, f)
                    arcname = os.path.relpath(p, OUT_DIR)
                    if f.endswith((".command", ".sh")):
                        # 2026-08-22 review fix: this script only ever runs on the Windows dev box
                        # (BASE_INSTALL/OUT_DIR above), so os.chmod(0o755) on these two launchers
                        # is a no-op on NTFS, and a plain z.write() derives its zip entry's Unix
                        # permission bits from that same no-exec Windows stat - the +x bit never
                        # makes it into the shipped zip either way. create_system=3 (Unix) tells
                        # extractors to honor external_attr as a Unix mode; without it macOS/Linux
                        # unzip tools ignore the permission word entirely regardless of its value.
                        zi = zipfile.ZipInfo.from_file(p, arcname)
                        zi.compress_type = zipfile.ZIP_DEFLATED
                        zi.create_system = 3
                        zi.external_attr = 0o100755 << 16  # regular file, rwxr-xr-x
                        with open(p, "rb") as fh:
                            z.writestr(zi, fh.read())
                    else:
                        z.write(p, arcname)
        print("zip done")


if __name__ == "__main__":
    main()
