"""Prepare dedicated installed TV OAuth client only for the Gradle child process."""
import json
from pathlib import Path
import os
import re
import subprocess
import sys

JSON_KEY = "M_LEAN_DRIVE_TV_CLIENT_JSON"
ID_KEY = "M_LEAN_DRIVE_TV_CLIENT_ID"
SECRET_KEY = "M_LEAN_DRIVE_TV_CLIENT_SECRET"
ID_PATTERN = re.compile(r"[A-Za-z0-9_.-]{8,256}\.apps\.googleusercontent\.com")
SECRET_PATTERN = re.compile(r"[A-Za-z0-9_.-]{8,256}")
MAX_JSON_BYTES = 16384


class ConfigError(ValueError):
    """Generic, non-secret setup failure."""


def unique_object(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ConfigError("Duplicate OAuth credential fields.")
        result[key] = value
    return result


def validate_pair(client_id, secret):
    if (not isinstance(client_id, str) or not ID_PATTERN.fullmatch(client_id)
            or not isinstance(secret, str) or not SECRET_PATTERN.fullmatch(secret)):
        raise ConfigError("Missing or malformed installed-device OAuth client pair.")
    return client_id, secret


def parse_json(raw):
    if not isinstance(raw, str) or not raw.strip() or len(raw.encode("utf-8")) > MAX_JSON_BYTES:
        raise ConfigError("Missing or oversized Google OAuth client JSON.")
    try:
        data = json.loads(raw, object_pairs_hook=unique_object)
    except (ValueError, RecursionError):
        raise ConfigError("Invalid Google OAuth client JSON.") from None
    # Google's downloaded installed clients use 'installed'; the explicit TV form
    # is also accepted. Never accept a web/service-account or mixed credential.
    if not isinstance(data, dict) or set(data) not in ({"installed"}, {"tv"}):
        raise ConfigError("Expected exactly one installed/TV OAuth client, not a web client.")
    client = next(iter(data.values()))
    if not isinstance(client, dict):
        raise ConfigError("Invalid installed-device OAuth client object.")
    return validate_pair(client.get("client_id"), client.get("client_secret"))


def prepare_environment(source, require_json=True):
    env = dict(source)
    raw = env.pop(JSON_KEY, "")
    client_id = env.pop(ID_KEY, "")
    secret = env.pop(SECRET_KEY, "")
    # JSON takes precedence; never silently fall back if a supplied JSON is bad.
    if raw:
        client_id, secret = parse_json(raw)
    elif not require_json:
        client_id, secret = validate_pair(client_id, secret)
    else:
        raise ConfigError("Missing dedicated Google TV client JSON.")
    env[ID_KEY] = client_id
    env[SECRET_KEY] = secret
    return env


def verify_build_config(root, client_id, secret):
    """Verify actual origin release generated fields, without exposing values."""
    # The source namespace remains the historical leankeykeyboard name.
    expected_fields = (
        'String DRIVE_TV_CLIENT_ID = "' + client_id + '";',
        'String DRIVE_TV_CLIENT_SECRET = "' + secret + '";',
    )
    try:
        candidates = list(Path(root).rglob("BuildConfig.java"))
        for candidate in candidates:
            parts = candidate.parts
            if not ("originRelease" in parts or ("origin" in parts and "release" in parts)):
                continue
            if not candidate.as_posix().endswith("/com/liskovsoft/leankeykeyboard/BuildConfig.java"):
                continue
            content = candidate.read_text(encoding="utf-8")
            if all(field in content for field in expected_fields):
                return True
    except (OSError, UnicodeError):
        return False
    return False


def main():
    if os.environ.get("GITHUB_ACTIONS") != "true":
        print("This configured release wrapper is for GitHub Actions only.", file=sys.stderr)
        return 1
    try:
        env = prepare_environment(os.environ)
    except ConfigError:
        print("::error::Configure the dedicated Google TV OAuth client in the repository secret M_LEAN_DRIVE_TV_CLIENT_JSON. No APK was built.", file=sys.stderr)
        return 1
    # The accepted restricted alphabet excludes newlines/workflow-command injection.
    # Mask individual values before Gradle can print them; do not print the JSON.
    print("::add-mask::"+env[ID_KEY], flush=True)
    print("::add-mask::"+env[SECRET_KEY], flush=True)
    print("Dedicated installed-device OAuth client configuration validated.", flush=True)
    # No GITHUB_ENV or persistence; only this Gradle child needs the client pair.
    result = subprocess.run(
        ["bash", "./gradlew", "--no-daemon", "--stacktrace",
         ":leankeykeyboard:testOriginReleaseUnitTest", ":leankeykeyboard:assembleOriginRelease"],
        env=env, check=False)
    if result.returncode:
        return result.returncode
    if not verify_build_config("leankeykeyboard/build/generated", env[ID_KEY], env[SECRET_KEY]):
        print("::error::Generated origin release OAuth configuration did not match the validated TV client.", file=sys.stderr)
        return 1
    print("Origin release Drive TV client configuration verified: configured=true.", flush=True)
    return 0


if __name__ == "__main__":
    sys.exit(main())
