extends SceneTree
## Headless checks for the updater helper (core/update_helper.gd): version parsing and
## ordering across release channels, the trusted download URL rule, and the HTTPRequest
## configuration shared by the desktop and Android updaters.
## Usage: godot --headless --path . --script res://tests/updates_test.gd

const UpdateHelper = preload("res://core/update_helper.gd")
const REPOSITORY := "https://github.com/Shinigamy19/power-of-chaos-port"

var _fails := 0


func _init() -> void:
	_run.call_deferred()


func _check(name: String, ok: bool, detail := "") -> void:
	if not ok:
		_fails += 1
	print("[ %s ] %s%s" % ["OK" if ok else "FAIL", name, "" if detail == "" else " (" + detail + ")"])


func _run() -> void:
	# --- version_parts: [major, minor, patch, channel, number] ---
	# Channel order is the index in [alpha, beta, rc, ""]: stable sorts after every prerelease.
	_check("stable parts", UpdateHelper.version_parts("v0.1.0") == [0, 1, 0, 3, 0])
	_check("v prefix is optional", UpdateHelper.version_parts("0.1.0") == [0, 1, 0, 3, 0])
	_check("alpha parts", UpdateHelper.version_parts("v0.1.0-alpha.4") == [0, 1, 0, 0, 4])
	_check("beta parts", UpdateHelper.version_parts("v0.2.0-beta.12") == [0, 2, 0, 1, 12])
	_check("rc parts", UpdateHelper.version_parts("v1.0.0-rc.1") == [1, 0, 0, 2, 1])
	_check("missing patch is invalid", UpdateHelper.version_parts("v1.2").is_empty())
	_check("unknown channel is invalid", UpdateHelper.version_parts("v1.2.3-gamma.1").is_empty())
	_check("prerelease without number is invalid", UpdateHelper.version_parts("v1.2.3-beta").is_empty())

	# --- newer: numeric comparison, channel before number ---
	_check("higher patch is newer", UpdateHelper.newer("v0.1.1", "v0.1.0"))
	_check("equal is not newer", not UpdateHelper.newer("v0.1.0", "v0.1.0"))
	_check("lower is not newer", not UpdateHelper.newer("v0.1.0", "v0.1.1"))
	_check("alpha numbers compare numerically", UpdateHelper.newer("v0.1.0-alpha.10", "v0.1.0-alpha.9"))
	_check("beta beats alpha regardless of number", UpdateHelper.newer("v0.1.0-beta.1", "v0.1.0-alpha.100"))
	_check("rc beats beta", UpdateHelper.newer("v0.1.0-rc.1", "v0.1.0-beta.9"))
	_check("stable beats rc", UpdateHelper.newer("v0.1.0", "v0.1.0-rc.1"))
	_check("alpha is not newer than stable", not UpdateHelper.newer("v0.1.0-alpha.1", "v0.1.0"))
	_check("minor beats a prerelease of the previous line", UpdateHelper.newer("v0.2.0-alpha.1", "v0.1.9"))
	_check("invalid candidate is never newer", not UpdateHelper.newer("nightly", "v0.1.0"))

	# --- trusted_asset: only release downloads of this repository, no query or fragment ---
	var asset := REPOSITORY + "/releases/download/v0.1.0-alpha.94/PowerOfChaos.exe"
	_check("release asset accepted", UpdateHelper.trusted_asset(asset, REPOSITORY))
	_check("foreign host rejected",
			not UpdateHelper.trusted_asset("https://example.com/releases/download/v1/PowerOfChaos.exe", REPOSITORY))
	_check("query rejected", not UpdateHelper.trusted_asset(asset + "?download=1", REPOSITORY))
	_check("fragment rejected", not UpdateHelper.trusted_asset(asset + "#notes", REPOSITORY))
	_check("repository url alone rejected", not UpdateHelper.trusted_asset(REPOSITORY, REPOSITORY))
	_check("lookalike host rejected",
			not UpdateHelper.trusted_asset(REPOSITORY + ".example/releases/download/v1/file.exe", REPOSITORY))

	# --- HTTPRequest configuration: normal metadata mode and the reset after a download ---
	var http := HTTPRequest.new()
	UpdateHelper.prepare_http(http)
	_check("http timeout", http.timeout == 30, str(http.timeout))
	_check("http body limit", http.body_size_limit == 4 * 1024 * 1024, str(http.body_size_limit))
	_check("http uses threads", http.use_threads)
	http.download_file = "user://PowerOfChaos.download"
	http.body_size_limit = 0
	http.timeout = 0
	UpdateHelper.reset_http(http)
	_check("download file cleared", http.download_file == "")
	_check("body limit restored", http.body_size_limit == 4 * 1024 * 1024)
	_check("timeout restored", http.timeout == 30)
	http.free()

	print("OK (updates)" if _fails == 0 else "FAILED (%d)" % _fails)
	quit(1 if _fails > 0 else 0)
