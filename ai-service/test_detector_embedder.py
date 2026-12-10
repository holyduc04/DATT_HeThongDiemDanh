"""Unit tests for SCRFD detector and the sole 512-D ArcFace embedder."""
from __future__ import annotations

from pathlib import Path
import unittest
from unittest.mock import patch

import numpy as np
from PIL import Image

import detector
import embedder

try:
    import app as ai_app
    _HAS_APP = True
except ImportError:
    ai_app = None
    _HAS_APP = False

AI_DIR = Path(__file__).resolve().parent
SAMPLE_AVATAR = AI_DIR / "testbench" / "test_user4_avatar.jpg"


class DetectorEmbedderTest(unittest.TestCase):
    @unittest.skipUnless(SAMPLE_AVATAR.is_file(), "Sample avatar image missing")
    def test_scrfd_detects_clean_masked_and_tight_crop_face(self):
        img = np.array(Image.open(SAMPLE_AVATAR).convert("RGB"))
        dets = detector.detect_faces(img, detector_type="scrfd")
        self.assertEqual(len(dets), 1)
        loc, lm, score = dets[0]
        self.assertIsNotNone(lm)
        self.assertEqual(lm.shape, (5, 2))
        self.assertGreater(score, 0.45)

        # Cover lower 42% of detected face (simulated mask)
        t, r, b, l = loc
        masked = img.copy()
        masked[t + int((b - t) * 0.58):b, l:r] = [210, 225, 240]
        dets_masked = detector.detect_faces(masked, detector_type="scrfd")
        self.assertEqual(len(dets_masked), 1)
        self.assertIsNotNone(dets_masked[0][1])

        # Tight crop directly around bbox -> edge-pad fallback should still find face
        tight_crop = img[t:b, l:r]
        dets_tight = detector.detect_faces(tight_crop, detector_type="scrfd")
        self.assertEqual(len(dets_tight), 1)

    @unittest.skipUnless(SAMPLE_AVATAR.is_file(), "Sample avatar image missing")
    def test_arcface_embedder_alignment_and_cache(self):
        e1 = embedder.create_embedder("arcface")
        e2 = embedder.create_embedder("arcface")
        self.assertIs(e1, e2)
        self.assertEqual(e1.get_vector_dimension(), 512)

        img = np.array(Image.open(SAMPLE_AVATAR).convert("RGB"))
        loc, lm, _ = detector.detect_faces(img, detector_type="scrfd")[0]
        v_clean = e1.embed(img, loc, landmarks=lm)
        self.assertEqual(v_clean.shape, (512,))
        self.assertAlmostEqual(float(np.linalg.norm(v_clean)), 1.0, places=4)
        self.assertLess(e1.compute_distance(v_clean, v_clean), 1e-5)

        t, r, b, l = loc
        masked = img.copy()
        masked[t + int((b - t) * 0.58):b, l:r] = [210, 225, 240]
        loc_m, lm_m, _ = detector.detect_faces(masked, detector_type="scrfd")[0]
        v_masked = e1.embed(masked, loc_m, landmarks=lm_m)
        self.assertLessEqual(e1.compute_distance(v_clean, v_masked), e1.get_tolerance())

    @unittest.skipUnless(_HAS_APP, "Flask AI application unavailable")
    def test_verify_route_auto_dispatches_512d_and_rejects_bad_dim(self):
        dummy_img = np.zeros((160, 160, 3), dtype=np.uint8)
        loc = (20, 140, 140, 20)
        client = ai_app.app.test_client()
        headers = {"X-API-Key": ai_app.API_KEY}

        # 512-D is accepted; legacy 128-D and other dimensions are rejected.
        with (
            patch("app.base64_to_image", return_value=dummy_img),
            patch("app._detect_faces_and_landmarks", return_value=[(loc, None)]),
            patch("app.occlusion_scores", return_value=(0.1, 0.1)),
            patch("app.predict_live", return_value={"score": 0.95, "live": True}),
        ):
            resp_bad = client.post(
                "/api/v1/verify",
                json={"image_base64": "x", "known_encoding": [0.1] * 256},
                headers=headers,
            )
            self.assertEqual(resp_bad.status_code, 400)
            self.assertEqual(resp_bad.json["status"], "INVALID_INPUT")

        with (
            patch("app.base64_to_image", return_value=dummy_img),
            patch("app._detect_faces_and_landmarks", return_value=[(loc, None)]),
            patch("app.occlusion_scores", return_value=(0.1, 0.1)),
            patch("app.predict_live", return_value={"score": 0.95, "live": True}),
            patch("app.create_embedder") as mock_factory,
        ):
            mock_factory.return_value.get_vector_dimension.return_value = 512
            mock_factory.return_value.embed.return_value = np.zeros(512, dtype=np.float64)
            mock_factory.return_value.compute_distance.return_value = 0.25
            mock_factory.return_value.get_tolerance.return_value = 0.70

            resp_512 = client.post(
                "/api/v1/verify",
                json={"image_base64": "x", "known_encoding": [0.1] * 512},
                headers=headers,
            )
            self.assertEqual(resp_512.status_code, 200)
            self.assertEqual(resp_512.json["status"], "MATCH")
            mock_factory.assert_called_with("arcface")

            resp_128 = client.post(
                "/api/v1/verify",
                json={"image_base64": "x", "known_encoding": [0.1] * 128},
                headers=headers,
            )
            self.assertEqual(resp_128.status_code, 400)
            self.assertEqual(resp_128.json["status"], "INVALID_INPUT")

    @unittest.skipUnless(_HAS_APP, "Flask AI application unavailable")
    def test_dlib_embedder_is_no_longer_supported(self):
        with self.assertRaises(ValueError):
            embedder.create_embedder("dlib")

    def test_normalize_aligned_chip_112(self):
        from PIL import Image as PilImage

        balanced = PilImage.fromarray(np.full((112, 112, 3), 120, dtype=np.uint8))
        self.assertIs(embedder._normalize_aligned_chip_112(balanced), balanced)

        dark = PilImage.fromarray(np.full((112, 112, 3), 60, dtype=np.uint8))
        norm_dark = np.asarray(embedder._normalize_aligned_chip_112(dark))
        self.assertGreater(float(norm_dark.mean()), 60.0)

        bright = PilImage.fromarray(np.full((112, 112, 3), 200, dtype=np.uint8))
        norm_bright = np.asarray(embedder._normalize_aligned_chip_112(bright))
        self.assertLess(float(norm_bright.mean()), 200.0)


if __name__ == "__main__":
    unittest.main()
