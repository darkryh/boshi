import unittest
from release_plan import plan


class ReleasePlan(unittest.TestCase):
    def test_merge_and_pull_request_only_validate(self):
        for event in ("push", "pull_request", "workflow_dispatch"):
            result = plan(event, "refs/heads/main", app=True, demo=True)
            self.assertFalse(result["publish"])
            self.assertEqual([], result["targets"])

    def test_stable_releases_only_target_enabled_hosts(self):
        for app, demo, targets in [(False, False, []), (True, False, ["app"]),
                                   (False, True, ["demo"]), (True, True, ["demo", "app"])]:
            result = plan("push", "refs/tags/v1.2.3", app=app, demo=demo)
            self.assertTrue(result["publish"])
            self.assertFalse(result["preview"])
            self.assertEqual(targets, result["targets"])

    def test_prereleases_never_auto_deploy(self):
        for suffix in ("RC1", "alpha04", "beta1"):
            result = plan("push", "refs/tags/v1.2.3-" + suffix, app=True, demo=True)
            self.assertTrue(result["preview"])
            self.assertEqual([], result["targets"])

    def test_invalid_refs_and_disabled_manual_target(self):
        for tag in ("v1", "v1.02.3", "v1.2.3/other", "v1.2.3;echo", "v1.2.3-dev"):
            with self.assertRaises(ValueError):
                plan("push", "refs/tags/" + tag)
        with self.assertRaises(ValueError):
            plan("workflow_dispatch", "refs/heads/main", "app", "v1.0.0")
        with self.assertRaises(ValueError):
            plan("workflow_dispatch", "refs/heads/feature", "demo", "v1.0.0", demo=True)

    def test_manual_uses_existing_release(self):
        result = plan("workflow_dispatch", "refs/heads/main", "demo", "v1.0.0-RC1", demo=True)
        self.assertFalse(result["publish"])
        self.assertEqual(["demo"], result["targets"])


if __name__ == "__main__":
    unittest.main()
