import unittest

from redact_log import PLACEHOLDER, redact


class RedactLogTest(unittest.TestCase):
    def assertGone(self, text: str, *secrets: str) -> None:
        out = redact(text)
        for secret in secrets:
            self.assertNotIn(secret, out)
        self.assertIn(PLACEHOLDER, out)

    def test_authorization_and_bearer(self):
        self.assertGone("Authorization: Bearer abcdef1234567890", "abcdef1234567890")
        self.assertGone("sent header authorization=Bearer tok_9999999999", "tok_9999999999")
        self.assertGone("retry with bearer ZZZZZZZZZZZZ now", "ZZZZZZZZZZZZ")

    def test_json_and_form_credentials(self):
        self.assertGone('{"password":"hunter2","user":"demo"}', "hunter2")
        self.assertGone("body: username=demo&password=hunter2&x=1", "hunter2")
        self.assertGone('{"access_token":"abc123xyz789"}', "abc123xyz789")

    def test_oss_signed_url_is_removed(self):
        url = (
            "https://bkt.oss-cn-beijing.aliyuncs.com/mobile/v1/audio/obj.m4a"
            "?OSSAccessKeyId=LTAI1234567890abcdef&Expires=1700000000&Signature=AbC%2Bdef%3D"
        )
        out = redact(f"PUT {url} 200")
        for secret in ("LTAI1234567890abcdef", "1700000000", "AbC%2Bdef%3D", "mobile/v1/audio/obj.m4a"):
            self.assertNotIn(secret, out)
        self.assertIn("bkt.oss-cn-beijing.aliyuncs.com", out)

    def test_generic_query_signature(self):
        self.assertGone("GET https://x.example/a?sig=SECRETVALUE&b=1", "SECRETVALUE")

    def test_cookie_and_jwt(self):
        self.assertGone("Cookie: session=abcdef; other=1", "abcdef")
        self.assertGone("jwt eyJhbGciOiJI.eyJzdWIiOiIx.c2lnbmF0dXJl end", "eyJhbGciOiJI")

    def test_plain_text_is_unchanged(self):
        line = "I/AiUpload: stage=Uploading progress=42 taskId=task-1\n"
        self.assertEqual(line, redact(line))


if __name__ == "__main__":
    unittest.main()
