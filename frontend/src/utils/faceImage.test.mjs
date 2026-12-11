import test from 'node:test';
import assert from 'node:assert/strict';
import { normalizeCroppedFaceUrl } from './faceImage.js';

test('normalizeCroppedFaceUrl prefixes raw base64 (including /9j/ JPEG headers) and preserves real URLs', () => {
  assert.equal(normalizeCroppedFaceUrl(null), null);
  assert.equal(normalizeCroppedFaceUrl('   '), null);

  const rawJpeg = '/9j/4AAQSkZJRgABAQAAAQABAAD/';
  assert.equal(normalizeCroppedFaceUrl(rawJpeg), `data:image/jpeg;base64,${rawJpeg}`);

  const rawPng = 'iVBORw0KGgoAAAANSUhEUg==';
  assert.equal(normalizeCroppedFaceUrl(rawPng), `data:image/jpeg;base64,${rawPng}`);

  const dataUrl = 'data:image/jpeg;base64,/9j/4AAQ==';
  assert.equal(normalizeCroppedFaceUrl(dataUrl), dataUrl);

  assert.equal(normalizeCroppedFaceUrl('http://localhost:9002/attendance/avatars/u1.jpg'), 'http://localhost:9002/attendance/avatars/u1.jpg');
  assert.equal(normalizeCroppedFaceUrl('https://cdn.example.com/a.jpg'), 'https://cdn.example.com/a.jpg');
  assert.equal(normalizeCroppedFaceUrl('/uploads/avatar/u1.jpg'), '/uploads/avatar/u1.jpg');
});
