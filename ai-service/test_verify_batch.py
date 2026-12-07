"""Unit tests for 2-stage verify_frames_batch Early Breaker, Quality Ranking & Batch FR."""
from __future__ import annotations

import unittest
from unittest.mock import MagicMock

import numpy as np

from liveness import occlusion_scores
from verify_pipeline import compute_yaw_ratio, verify_frames_batch


def _straight_landmarks():
    return np.array([
        [40.0, 50.0],   # left eye
        [80.0, 50.0],   # right eye
        [60.0, 70.0],   # nose centered -> yaw = 0.0
        [45.0, 90.0],
        [75.0, 90.0],
    ], dtype=np.float64)


def _turned_landmarks():
    return np.array([
        [40.0, 50.0],
        [80.0, 50.0],
        [74.0, 70.0],   # nose shifted -> yaw = 0.35
        [48.0, 90.0],
        [78.0, 90.0],
    ], dtype=np.float64)


class VerifyBatchPipelineTest(unittest.TestCase):
    def setUp(self):
        self.images = [np.zeros((160, 160, 3), dtype=np.uint8) for _ in range(3)]
        self.known_512 = [0.1] * 512
        self.loc = (10, 150, 150, 10)

    def _mock_embedder(self, distances: list[float]):
        emb = MagicMock()
        emb.get_vector_dimension.return_value = 512
        emb.get_tolerance.return_value = 0.70
        emb.embed_batch.side_effect = lambda items: [np.zeros(512, dtype=np.float64) for _ in items]
        emb.compute_distance.side_effect = distances
        return emb

    def test_spoof_in_first_frame_triggers_early_breaker_and_skips_arcface(self):
        detect_calls = 0

        def detect_fn(_img):
            nonlocal detect_calls
            detect_calls += 1
            return [(self.loc, _straight_landmarks())]

        emb = self._mock_embedder([0.2, 0.2])
        res = verify_frames_batch(
            self.images,
            self.known_512,
            allowed_dims={512},
            detect_fn=detect_fn,
            occlusion_fn=lambda _i, _l: (0.1, 0.1, False),
            liveness_fn=lambda _i, _l: {"score": 0.1, "live": False},
            embedder_factory=lambda _t: emb,
        )

        self.assertEqual(res["status"], "SPOOF_SUSPECTED")
        self.assertTrue(res["early_break"])
        self.assertEqual(res["early_break_reason"], "SPOOF")
        self.assertEqual(detect_calls, 1)
        emb.embed_batch.assert_not_called()

    def test_two_stage1_failures_trigger_early_breaker_before_frame_3(self):
        detect_calls = 0

        def detect_fn(_img):
            nonlocal detect_calls
            detect_calls += 1
            return []

        emb = self._mock_embedder([0.2])
        res = verify_frames_batch(
            self.images,
            self.known_512,
            allowed_dims={512},
            detect_fn=detect_fn,
            skin_ratio_fn=lambda _img: 0.0,
            embedder_factory=lambda _t: emb,
        )

        self.assertEqual(res["status"], "NO_FACE")
        self.assertTrue(res["early_break"])
        self.assertEqual(detect_calls, 2)
        emb.embed_batch.assert_not_called()

    def test_ranking_prioritizes_unoccluded_straight_frames_and_early_accepts_2_of_2(self):
        # Frame 0: turned + occluded; Frame 1: straight + clean (distance 0.28); Frame 2: straight + clean (distance 0.19)
        landmarks_by_call = [_turned_landmarks(), _straight_landmarks(), _straight_landmarks()]
        occ_by_call = [(0.8, 0.1, True), (0.1, 0.1, False), (0.1, 0.1, False)]
        pad_by_call = [0.95, 0.90, 0.96]
        idx_holder = {"d": 0, "o": 0, "l": 0}

        def detect_fn(_img):
            i = idx_holder["d"]
            idx_holder["d"] += 1
            return [(self.loc, landmarks_by_call[i])]

        def occ_fn(_img, _loc):
            i = idx_holder["o"]
            idx_holder["o"] += 1
            return occ_by_call[i]

        def live_fn(_img, _loc):
            i = idx_holder["l"]
            idx_holder["l"] += 1
            return {"score": pad_by_call[i], "live": True}

        # Ranked order should be [Frame 2, Frame 1, Frame 0]; Top-2 = [2, 1] -> both match -> early accept!
        emb = self._mock_embedder([0.19, 0.28])
        res = verify_frames_batch(
            self.images,
            self.known_512,
            allowed_dims={512},
            detect_fn=detect_fn,
            occlusion_fn=occ_fn,
            liveness_fn=live_fn,
            embedder_factory=lambda _t: emb,
        )

        self.assertEqual(res["status"], "MATCH")
        self.assertTrue(res["match"])
        self.assertEqual(res["best_frame_index"], 2)
        self.assertAlmostEqual(res["distance"], 0.19, places=4)
        self.assertEqual(res["early_break_reason"], "EARLY_ACCEPT_2_OF_2")
        self.assertEqual(emb.embed_batch.call_count, 1)
        self.assertEqual(len(emb.embed_batch.call_args[0][0]), 2)
        statuses = {item["index"]: item["status"] for item in res["per_frame"]}
        self.assertEqual(statuses[0], "SKIPPED_FR")

    def test_one_of_two_match_evaluates_third_frame(self):
        emb = self._mock_embedder([0.22, 0.92, 0.31])
        res = verify_frames_batch(
            self.images,
            self.known_512,
            allowed_dims={512},
            detect_fn=lambda _img: [(self.loc, _straight_landmarks())],
            occlusion_fn=lambda _i, _l: (0.1, 0.1, False),
            liveness_fn=lambda _i, _l: {"score": 0.95, "live": True},
            embedder_factory=lambda _t: emb,
        )

        self.assertEqual(res["status"], "MATCH")
        self.assertEqual(emb.embed_batch.call_count, 2)
        self.assertAlmostEqual(res["distance"], 0.22, places=4)

    def test_compute_yaw_ratio(self):
        self.assertAlmostEqual(compute_yaw_ratio(_straight_landmarks()), 0.0, places=4)
        self.assertGreater(abs(compute_yaw_ratio(_turned_landmarks())), 0.3)

    def test_occlusion_scores_backlit_upper_band_does_not_false_trigger(self):
        rng = np.random.default_rng(7)
        base_tex = rng.integers(80, 140, size=(90, 60), dtype=np.uint8).astype(np.float32)
        # Simulate backlit upper face (darker by 0.45x) while preserving edge texture
        base_tex[:30, :] = base_tex[:30, :] * 0.45
        mouth_sc, eyes_sc = occlusion_scores(base_tex)
        self.assertLess(eyes_sc, 0.40)
        self.assertLess(mouth_sc, 0.40)


if __name__ == "__main__":
    unittest.main()
