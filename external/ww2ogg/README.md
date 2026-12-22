# ww2ogg codebook data

The Wwise Vorbis handling in `app/src/main/cpp/decoders/WwiseVorbis.cpp` and
the codebook blob in `WwiseCodebooks.h` come from
[ww2ogg](https://github.com/hcs64/ww2ogg) by Adam Gashlin (hcs), which is
distributed under the BSD-3-Clause notice in `COPYING`. The codebook tables
themselves are Xiph.Org aoTuV 6.03 data.

Wwise strips these codebooks from every bank and media file, so a decoder needs
its own copy to rebuild a normal Vorbis setup header. SiliconPlayer keeps that
copy compiled in: `app/src/main/cpp/decoders/WwiseCodebooks.h` carries the
74,387-byte blob verbatim as a constexpr array, so nothing is read from disk at
build or run time. This folder only carries the upstream license notice.
