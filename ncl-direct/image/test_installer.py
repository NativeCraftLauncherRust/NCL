# SPDX-License-Identifier: GPL-2.0-or-later
import hashlib
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
import install_game as game
import login


class Tests(unittest.TestCase):
    def test_pins(self):
        self.assertEqual({s.removeprefix("libraries/") for s in game.PINS
                          if s.startswith("libraries/")},
                         set((game.HERE.parent / "libraries.txt").read_text().splitlines()))
        self.assertEqual(len(game.PINS), 26)

    @patch("install_game.time.sleep", return_value=None)
    def test_files(self, _sleep):
        sha = hashlib.sha1(b"test").hexdigest()
        asset = f"assets/objects/{sha[:2]}/{sha}"
        data = {asset: b"test", game.CLIENT: b"client", game.INDEX: json.dumps(
            {"objects": {"one": {"hash": sha}, "two": {"hash": sha}}}).encode()}
        pins = {f: hashlib.sha1(data[f]).hexdigest() for f in (game.CLIENT, game.INDEX)}
        calls = []

        def mock(name, _sha, out):
            calls.append(name)
            out.write(data[name])

        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            game.install(root, print, mock, pins)
            self.assertCountEqual(calls, list(data))
            calls.clear()
            game.install(root, print, mock, pins)
            self.assertFalse(calls)
            (root / asset).write_bytes(b"corrupted")
            game.install(root, print, mock, pins)
            self.assertEqual(calls, [asset])
            (root / asset).unlink()
            data[asset] = b"corrupt"
            with self.assertRaisesRegex(RuntimeError, "Checksum"):
                game.install(root, print, mock, pins)
            self.assertFalse((root / asset).exists())
            self.assertFalse(list(root.rglob("*.part")))

    @patch("login.time.sleep", return_value=None)
    def test_sign_in(self, _sleep):
        def responses(owned):
            values = iter([dict(user_code="example", device_code="private",
                                verification_uri="https://microsoft.com/link", expires_in=300),
                           {"error": "authorization_pending"}, {"error": "slow_down"},
                           dict(access_token="ms"), dict(Token="xbox"),
                           dict(Token="xsts", DisplayClaims={"xui": [{"uhs": "uh"}]}),
                           dict(access_token="minecraft"),
                           {"items": [{"name": "game_minecraft"}] if owned else []},
                           dict(name="Player1", id="f" * 32)])
            return lambda *_args, **_kwargs: next(values)

        messages = []
        result = login.login(messages.append, responses(True))
        self.assertEqual(result["NCL_MODE"], "licensed")
        self.assertNotIn("private", str(messages))
        with self.assertRaisesRegex(RuntimeError, "entitlement"):
            login.login(messages.append, responses(False))


if __name__ == "__main__":
    unittest.main()
