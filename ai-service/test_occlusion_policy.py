import unittest
from unittest.mock import patch

import numpy as np

from app import API_KEY, OCCLUDED, OCCLUSION_THRESHOLD, FaceError, app, check_occlusion


class OcclusionPolicyTest(unittest.TestCase):
    def setUp(self):
        self.image = np.zeros((80, 80, 3), dtype=np.uint8)
        self.location = (0, 80, 80, 0)

    def check_scores(self, mouth, eyes, **options):
        with patch("app.occlusion_scores", return_value=(mouth, eyes)):
            return check_occlusion(self.image, self.location, **options)

    def test_verify_allows_one_occluded_region(self):
        high = OCCLUSION_THRESHOLD
        low = max(0.0, high - 0.1)
        self.assertEqual(
            self.check_scores(high, low, tolerate_mouth=True, tolerate_eyes=True),
            (high, low, True),
        )
        self.assertEqual(
            self.check_scores(low, high, tolerate_mouth=True, tolerate_eyes=True),
            (low, high, True),
        )

    def test_verify_rejects_when_both_regions_are_occluded(self):
        with self.assertRaises(FaceError) as raised:
            self.check_scores(
                OCCLUSION_THRESHOLD,
                OCCLUSION_THRESHOLD,
                tolerate_mouth=True,
                tolerate_eyes=True,
            )
        self.assertEqual(raised.exception.code, OCCLUDED)
        self.assertIn("remove", str(raised.exception).lower())

    def test_enrollment_still_rejects_occluded_region(self):
        with self.assertRaises(FaceError) as raised:
            self.check_scores(OCCLUSION_THRESHOLD, 0.0)
        self.assertEqual(raised.exception.code, OCCLUDED)

    def test_verify_route_stops_before_pad_when_both_regions_are_occluded(self):
        with (
            patch("app.base64_to_image", return_value=self.image),
            patch("app.detect_face_locations_fast", return_value=[self.location]),
            patch("app.occlusion_scores", return_value=(OCCLUSION_THRESHOLD, OCCLUSION_THRESHOLD)),
            patch("app.predict_live") as predict_live,
        ):
            response = app.test_client().post(
                "/api/v1/verify",
                json={"image_base64": "image", "known_encoding": [0.0] * 128},
                headers={"X-API-Key": API_KEY},
            )
        self.assertEqual(response.status_code, 400)
        self.assertEqual(response.json["status"], OCCLUDED)
        predict_live.assert_not_called()

    def test_verify_route_suggests_removing_accessory_after_occluded_mismatch(self):
        with (
            patch("app.base64_to_image", return_value=self.image),
            patch("app.detect_face_locations_fast", return_value=[self.location]),
            patch("app.occlusion_scores", return_value=(OCCLUSION_THRESHOLD, 0.0)),
            patch("app.predict_live", return_value={"score": 0.9, "live": True}) as predict_live,
            patch("app.predict_rf", return_value={"rf_live": True, "rf_proba": 0.9}),
            patch("app.create_embedder") as create_embedder,
        ):
            create_embedder.return_value.embed.return_value = np.zeros(128)
            create_embedder.return_value.compute_distance.return_value = 0.8
            create_embedder.return_value.get_tolerance.return_value = 0.45
            response = app.test_client().post(
                "/api/v1/verify",
                json={"image_base64": "image", "known_encoding": [0.0] * 128},
                headers={"X-API-Key": API_KEY},
            )
        self.assertEqual(response.status_code, 400)
        self.assertEqual(response.json["status"], OCCLUDED)
        predict_live.assert_called_once()

    def test_verify_route_accepts_occluded_region_when_face_matches(self):
        with (
            patch("app.base64_to_image", return_value=self.image),
            patch("app.detect_face_locations_fast", return_value=[self.location]),
            patch("app.occlusion_scores", return_value=(OCCLUSION_THRESHOLD, 0.0)),
            patch("app.predict_live", return_value={"score": 0.9, "live": True}),
            patch("app.predict_rf", return_value={"rf_live": True, "rf_proba": 0.9}),
            patch("app.create_embedder") as create_embedder,
        ):
            create_embedder.return_value.embed.return_value = np.zeros(128)
            create_embedder.return_value.compute_distance.return_value = 0.3
            create_embedder.return_value.get_tolerance.return_value = 0.45
            response = app.test_client().post(
                "/api/v1/verify",
                json={"image_base64": "image", "known_encoding": [0.0] * 128},
                headers={"X-API-Key": API_KEY},
            )
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json["status"], "MATCH")


if __name__ == "__main__":
    unittest.main()
