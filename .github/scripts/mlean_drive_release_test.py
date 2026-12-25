import json
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from mlean_drive_release import (
    ConfigError, ID_KEY, SECRET_KEY, JSON_KEY, parse_json, prepare_environment, verify_build_config
)

PAIR = ("neutral-test-123.apps.googleusercontent.com", "neutral-fake-secret")
CLIENT = dict(client_id=PAIR[0], client_secret=PAIR[1], token_uri="https://oauth2.googleapis.com/token")


class CredentialParserTest(unittest.TestCase):
    def test_installed_and_tv_object(self):
        for key in ["installed", "tv"]:
            self.assertEqual(PAIR, parse_json(json.dumps({key: CLIENT})))

    def test_reject_web_mixed_and_missing(self):
        for raw in [json.dumps({"web": CLIENT}), json.dumps({"web": CLIENT, "installed": CLIENT}),
                    json.dumps({"installed": {}}), "{}", "[]", "", "not json",
                    '{"installed":{"client_id":"a","client_id":"b","client_secret":"c"}}',
                    '{"installed":{},"installed":{}}', " "*16385]:
            with self.assertRaises(ConfigError):
                parse_json(raw)

    def test_no_injection_or_other_credential_shapes(self):
        for secret in ["tiny", "fake\noutput=secret", "fake%0Asecret", "fake=invalid-secret", 123]:
            with self.assertRaises(ConfigError):
                parse_json(json.dumps({"installed":dict(CLIENT, client_secret=secret)}))
        with self.assertRaises(ConfigError):
            parse_json(json.dumps({"type":"service_account", "private_key":"neutral-fake"}))

    def test_json_precedence_and_child_only_pair(self):
        source = {JSON_KEY:json.dumps({"installed": CLIENT}),
                  ID_KEY:"wrong-legacy", SECRET_KEY:"wrong-legacy", "UNCHANGED":"yes"}
        env = prepare_environment(source)
        self.assertNotIn(JSON_KEY, env)
        self.assertEqual(PAIR,(env[ID_KEY],env[SECRET_KEY]))
        self.assertEqual("yes",env["UNCHANGED"])
        self.assertIn(JSON_KEY,source)  # caller's environment not mutated

    def test_missing_or_partial_fail_before_gradle(self):
        for source in [{},{ID_KEY:PAIR[0]},{SECRET_KEY:PAIR[1]},
                       {JSON_KEY:"invalid",ID_KEY:PAIR[0],SECRET_KEY:PAIR[1]}]:
            with self.assertRaises(ConfigError):
                prepare_environment(source)
        with self.assertRaises(ConfigError):
            prepare_environment({ID_KEY:PAIR[0],SECRET_KEY:PAIR[1]})
        self.assertEqual(PAIR, tuple(prepare_environment({ID_KEY:PAIR[0],SECRET_KEY:PAIR[1]}, require_json=False)[k]
                                     for k in (ID_KEY,SECRET_KEY)))

    def test_verify_generated_origin_release_only(self):
        with TemporaryDirectory() as tmp:
            root=Path(tmp)
            target=root/"source/buildConfig/origin/release/com/liskovsoft/leankeykeyboard/BuildConfig.java"
            target.parent.mkdir(parents=True)
            target.write_text('public static final String DRIVE_TV_CLIENT_ID = "'+PAIR[0]+'";')
            self.assertFalse(verify_build_config(root,*PAIR))
            target.write_text('public static final String DRIVE_TV_CLIENT_ID = "'+PAIR[0]+'";\n'
                              'public static final String DRIVE_TV_CLIENT_SECRET = "'+PAIR[1]+'";')
            self.assertTrue(verify_build_config(root,*PAIR))
            self.assertFalse(verify_build_config(root,PAIR[0],"wrong-fake-secret"))
            debug=root/"source/buildConfig/origin/debug/com/liskovsoft/leankeykeyboard/BuildConfig.java"
            debug.parent.mkdir(parents=True)
            target.rename(debug)
            self.assertFalse(verify_build_config(root,*PAIR))


if __name__ == "__main__":
    unittest.main()
