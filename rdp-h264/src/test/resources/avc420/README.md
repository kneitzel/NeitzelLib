# Synthetic AVC420 fixtures

Both Annex B files were generated from constant-color YUV420 planes. The
32×32 stream contains a High profile IDR and two predicted pictures with
CABAC and two slices. The 48×16 stream is a Constrained Baseline IDR used to
check a coded-size change. Access unit delimiters are enabled and SEI messages
are removed. FFmpeg supplied reference YUV planes for the assertions.

| Stream | Input frame Y, U, V | Reference planes |
| --- | --- | --- |
| frames.h264 | 64, 128, 128 | 56, 128, 128 |
| frames.h264 | 100, 90, 206 | 84, 94, 215 |
| frames.h264 | 180, 164, 73 | 198, 158, 67 |
| resize.h264 | 128, 128, 128 | Constrained Baseline, 48×16 |

Encode the solid planes at 30 fps with libx264. Use the ultrafast preset,
zerolatency tune, QP 12, full-range BT.709 flags and
`-bsf:v filter_units=remove_types=6`. The High profile used
`cabac=1:ref=1:slices=2:repeat-headers=1:aud=1:keyint=60:scenecut=0:8x8dct=1`.
The Constrained Baseline encode used `repeat-headers=1:aud=1:keyint=60`.

`avc444-1.h264` and `avc444-2.h264` contain four 32×32 pictures each. The
first is an IDR. The rest are predictive. In alternating order they encode
the main view, auxiliary view, a newer main view, and a newer auxiliary view.
The auxiliary planes pack distinct U/V samples by pixel parity and by
macroblock using the original AVC444 or AVC444v2 layout. The High-profile
encode uses the same flags above with QP 8 and `constrained-intra=1`.
FFmpeg decoded the reference planes. The checked-in expected RGB samples
were computed from those planes using the inverse 2×2 filter for the
even/even chroma sample and full-range BT.709. The fixtures contain no
live desktop data.
