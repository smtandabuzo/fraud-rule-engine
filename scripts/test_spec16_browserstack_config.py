#!/usr/bin/env python3
"""Fast, credential-free checks for Spec 16 BrowserStack platform isolation."""
import importlib.util
import pathlib
import unittest


spec = importlib.util.spec_from_file_location(
    "spec16_browserstack_config",
    pathlib.Path(__file__).with_name("spec16-browserstack-config.py"),
)
assert spec and spec.loader
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


class Spec16PlatformProfileTests(unittest.TestCase):
    def test_full_non_ios_has_exactly_three_non_ios_platforms(self):
        config = module.render("synthetic-user", "synthetic-secret", "full_non_ios")
        self.assertEqual(config.count("    playwrightConfigOptions:"), 3)
        self.assertIn("name: windows-chrome", config)
        self.assertIn("name: macos-safari", config)
        self.assertIn("name: android-chrome", config)
        self.assertNotIn("name: ios-safari", config)

    def test_ios_single_has_only_one_iphone_platform(self):
        config = module.render("synthetic-user", "synthetic-secret", "ios_single")
        self.assertEqual(config.count("    playwrightConfigOptions:"), 1)
        self.assertIn("name: ios-safari", config)
        self.assertNotIn("name: windows-chrome", config)
        self.assertNotIn("name: macos-safari", config)
        self.assertNotIn("name: android-chrome", config)

    def test_original_full_profile_preserved_for_legacy_compatibility(self):
        config = module.render("synthetic-user", "synthetic-secret", "full")
        self.assertEqual(config.count("    playwrightConfigOptions:"), 4)

    def test_no_credentials_means_failure(self):
        with self.assertRaises(ValueError):
            module.render("", "secret", "ios_single")


if __name__ == "__main__":
    unittest.main()
