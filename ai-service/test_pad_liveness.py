"""Unit tests for PAD liveness bundle loading and feature contract."""
from __future__ import annotations

from pathlib import Path
import unittest

import numpy as np

import rf_liveness


class PadLivenessTest(unittest.TestCase):
    def setUp(self):
        self._orig_path = rf_liveness.RF_MODEL_PATH
        self._orig_bundle = rf_liveness._bundle
        rf_liveness.RF_MODEL_PATH = str(Path(__file__).resolve().parent / "models" / "liveness_rf.pkl")
        rf_liveness._bundle = None

    def tearDown(self):
        rf_liveness.RF_MODEL_PATH = self._orig_path
        rf_liveness._bundle = self._orig_bundle

    def test_bundle_loads_and_matches_56_features(self):
        bundle = rf_liveness.get_bundle()
        self.assertEqual(len(bundle["feature_names"]), 56)
        self.assertEqual(bundle.get("model_type"), "HistGradientBoostingClassifier")
        self.assertTrue(hasattr(bundle["classifier"], "predict_proba"))

    def test_extract_rf_features_keys_match_bundle_exactly(self):
        bundle = rf_liveness.get_bundle()
        img = np.full((160, 160, 3), 128, dtype=np.uint8)
        feats = rf_liveness.extract_rf_features(img, (20, 140, 140, 20), 0.92, True)
        self.assertEqual(len(feats), 56)
        self.assertEqual(set(feats.keys()), set(bundle["feature_names"]))

    def test_predict_rf_returns_valid_contract(self):
        img = np.full((160, 160, 3), 128, dtype=np.uint8)
        res = rf_liveness.predict_rf(img, (20, 140, 140, 20), 0.92, True)
        self.assertEqual(set(res.keys()), {"rf_live", "rf_proba"})
        self.assertIsInstance(res["rf_live"], bool)
        self.assertGreaterEqual(res["rf_proba"], 0.0)
        self.assertLessEqual(res["rf_proba"], 1.0)
        self.assertEqual(res["rf_live"], res["rf_proba"] >= rf_liveness.RF_THRESHOLD)


if __name__ == "__main__":
    unittest.main()
