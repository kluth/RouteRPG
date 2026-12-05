import copy
import unittest

from publish import BASE, UPLOAD, PACKAGE, CORE_REF, WEAR_REF, PROD_REF, Blocked, Play, check_core_access, push_core, push_production, target_for

SHA = "a" * 40


def release(code, status="completed"):
    return {"status": status, "versionCodes": [str(code)]}


class FakePlay(Play):
    def __init__(self):
        self.log = []
        self.current = {
            "internal": {"track": "internal", "releases": [release(21)]},
            "wear:internal": {"track": "wear:internal", "releases": [release(20)]},
            "production": {"track": "production", "releases": []},
        }
        self.pending = {}
        self.uploaded = 1001
        self.fail_commit = False

    def call(self, method, url, data=None, binary=False):
        self.log.append((method, url))
        if (method, url) == ("POST", BASE):
            self.pending = copy.deepcopy(self.current)
            return {"id": "test-edit"}
        if url.startswith(UPLOAD) and method == "POST" and binary:
            return {"versionCode": self.uploaded}
        if url.endswith("/tracks"):
            return {"tracks": list(self.pending.values())}
        if "/tracks/" in url:
            target = url.rsplit("/", 1)[-1]
            if method == "GET":
                return self.pending[target]
            self.pending[target] = data
            return data
        if url.endswith(":validate"):
            return {}
        if url.endswith(":commit?changesInReviewBehavior=ERROR_IF_IN_REVIEW"):
            if self.fail_commit:
                raise Blocked("review already in progress")
            self.current = self.pending
            return {"id": "test-edit"}
        if method == "DELETE":
            return {}
        raise AssertionError((method, url))

    def mutations(self):
        return [v for op, v in self.log if op == "PUT" or ":commit" in v or v.startswith(UPLOAD)]


class PublisherTests(unittest.TestCase):
    def proof(self, code=21):
        return {"source_sha": SHA, "package": PACKAGE, "track": "internal", "version_code": code,
                "aab_sha256": "b" * 64, "outcome": "committed-and-verified"}

    def test_preflight_reads_inventory_and_discards_without_any_mutation(self):
        for target in ("internal", "wear:internal"):
            fake = FakePlay()
            check_core_access(fake, target)
            self.assertEqual([op for op, _ in fake.log], ["POST", "GET", "DELETE"])
            self.assertTrue(fake.log[1][1].endswith("/tracks"))
            self.assertEqual(fake.mutations(), [])

    def test_missing_expected_track_never_guesses_or_writes(self):
        fake = FakePlay()
        del fake.current["internal"]
        with self.assertRaisesRegex(Blocked, "expected target internal"):
            check_core_access(fake, "internal")
        self.assertEqual([op for op, _ in fake.log], ["POST", "GET", "DELETE"])
        self.assertEqual(fake.mutations(), [])

    def test_exact_push_refs_only(self):
        for ref, track in [(CORE_REF, "internal"), (WEAR_REF, "wear:internal"), (PROD_REF, "production")]:
            self.assertEqual(target_for(ref, "push"), track)
        for ref, event in [(PROD_REF, "pull_request"), ("refs/tags/production", "push"),
                           ("refs/heads/main", "push"), (CORE_REF, "workflow_dispatch")]:
            with self.assertRaises(Blocked):
                target_for(ref, event)

    def test_phone_core_only(self):
        fake = FakePlay()
        push_core(fake, "internal", 1001, "0.2.101", b"fixture")
        self.assertEqual(fake.current["internal"]["releases"][0]["versionCodes"], ["1001"])
        self.assertEqual(fake.current["wear:internal"]["releases"], [release(20)])
        self.assertEqual(fake.current["production"]["releases"], [])
        paths = [u for _, u in fake.log]
        self.assertLess(next(i for i, u in enumerate(paths) if ":validate" in u),
                        next(i for i, u in enumerate(paths) if ":commit" in u))

    def test_wear_core_only(self):
        fake = FakePlay()
        push_core(fake, "wear:internal", 1001, "0.1.101-wear", b"fixture")
        self.assertEqual(fake.current["internal"]["releases"], [release(21)])
        self.assertEqual(fake.current["wear:internal"]["releases"][0]["versionCodes"], ["1001"])

    def test_no_downgrade_and_no_overwrite_of_unfinished_release(self):
        for track in ("internal", "wear:internal"):
            fake = FakePlay()
            fake.current["production"]["releases"] = [release(3000)]
            with self.assertRaisesRegex(Blocked, "not above"):
                push_core(fake, track, 1001, "0.2.101", b"fixture")
            self.assertEqual(fake.mutations(), [])
            fake = FakePlay()
            fake.current[track]["releases"] = [release(20, "draft")]
            with self.assertRaisesRegex(Blocked, "unfinished"):
                push_core(fake, track, 1001, "0.2.101", b"fixture")
            self.assertEqual(fake.mutations(), [])

    def test_manifest_upload_mismatch_never_reaches_track_write(self):
        fake = FakePlay()
        fake.uploaded = 1002
        with self.assertRaisesRegex(Blocked, "different version"):
            push_core(fake, "internal", 1001, "0.2.101", b"fixture")
        self.assertFalse(any(op == "PUT" or ":commit" in path for op, path in fake.log))

    def test_production_promotes_same_existing_code_without_reupload(self):
        fake = FakePlay()
        push_production(fake, self.proof(), SHA)
        self.assertEqual(fake.current["production"]["releases"], [release(21)])
        self.assertFalse(any(v.startswith(UPLOAD) for v in fake.mutations()))

    def test_missing_stale_or_wear_proof_never_mutates_production(self):
        for proof in [self.proof(20), dict(self.proof(), track="wear:internal"),
                      dict(self.proof(), source_sha="c" * 40), dict(self.proof(), aab_sha256="bad"), {}]:
            fake = FakePlay()
            with self.assertRaises(Blocked):
                push_production(fake, proof, SHA)
            self.assertEqual(fake.mutations(), [])

    def test_hold_public_rollout_preserved(self):
        fake = FakePlay()
        fake.current["production"]["releases"] = [release(19, "inProgress")]
        with self.assertRaisesRegex(Blocked, "staged"):
            push_production(fake, self.proof(), SHA)
        self.assertEqual(fake.mutations(), [])

    def test_commit_conflict_refuses_retry_and_discards_edit(self):
        fake = FakePlay()
        fake.fail_commit = True
        with self.assertRaisesRegex(Blocked, "already in progress"):
            push_core(fake, "internal", 1001, "0.2.101", b"fixture")
        self.assertEqual(sum(":commit" in v for _, v in fake.log), 1)
        self.assertTrue(any(op == "DELETE" for op, _ in fake.log))
        self.assertEqual(fake.current["internal"]["releases"], [release(21)])


if __name__ == "__main__":
    unittest.main()
