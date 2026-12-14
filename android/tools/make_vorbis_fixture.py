#!/usr/bin/env python3
"""Writes a small Ogg Vorbis file with a known rate, channel count and length, for the Android AudioDecoder tests.

No encoder library: the stream is the smallest valid Vorbis setup (Vorbis I specification): one short-block mode, a
floor 1 with only its two end posts, and a residue type 1 whose value book holds -1 and +1. Each packet's residue signs
come from a 16-bit LFSR, so the decoded signal is steady noise, not silence. The last page's granule position ends the
stream mid-packet, so decoders must trim the end, as they do for any real Vorbis file.

    python3 android/tools/make_vorbis_fixture.py android/src/androidTest/assets/audio/noise-22050-stereo.ogg
"""
import struct
import sys

RATE = 22050
CHANNELS = 2
FRAMES = 22050  # 1 s; not a multiple of the 128 frames a packet adds, so the last page trims
BLOCK_EXP = 8  # short blocks of 256 samples: each packet after the first adds 128 frames
HALF = (1 << BLOCK_EXP) // 2
PARTITION = 8
FLOOR_Y = 40  # x multiplier 4 = 160 in the inverse dB table: stb_vorbis peaks at 3048 of 32767, no clipping
PACKETS_PER_PAGE = 32


class Bits:
    """Vorbis packs fields least significant bit first."""

    def __init__(self):
        self.out = bytearray()
        self.bit = 0

    def write(self, value, count):
        for i in range(count):
            if self.bit == 0:
                self.out.append(0)
            if (value >> i) & 1:
                self.out[-1] |= 1 << self.bit
            self.bit = (self.bit + 1) % 8

    def bytes(self):
        return bytes(self.out)


def float32(value):
    """Vorbis float: 21-bit mantissa, 10-bit exponent biased by 788, sign. Only for +-2^k here."""
    sign = 1 if value < 0 else 0
    value = abs(value)
    exponent = 0
    while value >= 2:
        value /= 2
        exponent += 1
    assert value == 1
    return (sign << 31) | ((exponent - 20 + 788) << 21) | (1 << 20)


def common_header(bits, kind):
    bits.write(kind, 8)
    for c in b"vorbis":
        bits.write(c, 8)


def identification():
    b = Bits()
    common_header(b, 1)
    b.write(0, 32)  # version
    b.write(CHANNELS, 8)
    b.write(RATE, 32)
    b.write(0, 32)
    b.write(0, 32)
    b.write(0, 32)  # bitrates
    b.write(BLOCK_EXP, 4)
    b.write(BLOCK_EXP, 4)  # blocksize_1 may equal blocksize_0
    b.write(1, 1)  # framing
    return b.bytes()


def comment():
    b = Bits()
    common_header(b, 3)
    vendor = b"skate AND-9 fixture"
    b.write(len(vendor), 32)
    for c in vendor:
        b.write(c, 8)
    b.write(0, 32)  # no comments
    b.write(1, 1)
    return b.bytes()


def codebook(b, lookup):
    b.write(0x564342, 24)
    b.write(1, 16)  # dimensions
    b.write(2, 24)  # entries
    b.write(0, 1)  # not ordered
    b.write(0, 1)  # not sparse
    b.write(0, 5)
    b.write(0, 5)  # both codeword lengths 1
    if not lookup:
        b.write(0, 4)
        return
    b.write(1, 4)  # lookup type 1
    b.write(float32(-1.0), 32)  # minimum
    b.write(float32(2.0), 32)  # delta
    b.write(0, 4)  # 1 bit per multiplicand
    b.write(0, 1)  # not a sequence
    b.write(0, 1)
    b.write(1, 1)  # multiplicands 0 and 1: -1 and +1


def setup():
    b = Bits()
    common_header(b, 5)
    b.write(1, 8)  # 2 codebooks: 0 classifies the residue, 1 holds its values
    codebook(b, lookup=False)
    codebook(b, lookup=True)
    b.write(0, 6)
    b.write(0, 16)  # one placeholder time transform
    b.write(0, 6)
    b.write(1, 16)  # one floor, type 1
    b.write(0, 5)  # no partitions: only the posts at x = 0 and x = 2^rangebits
    b.write(3, 2)  # multiplier 4
    b.write(BLOCK_EXP - 1, 4)  # rangebits: x = 0 .. HALF
    b.write(0, 6)
    b.write(1, 16)  # one residue, type 1
    b.write(0, 24)  # begin
    b.write(HALF, 24)  # end
    b.write(PARTITION - 1, 24)
    b.write(1, 6)  # 2 classifications
    b.write(0, 8)  # classbook
    b.write(0, 3)
    b.write(0, 1)  # class 0: no pass
    b.write(1, 3)
    b.write(0, 1)  # class 1: pass 0
    b.write(1, 8)  # class 1 pass 0 reads book 1
    b.write(0, 6)
    b.write(0, 16)  # one mapping, type 0
    b.write(0, 1)  # one submap
    b.write(0, 1)  # no coupling
    b.write(0, 2)
    b.write(0, 8)
    b.write(0, 8)
    b.write(0, 8)  # submap 0: floor 0, residue 0
    b.write(0, 6)  # one mode
    b.write(0, 1)  # short block
    b.write(0, 16)
    b.write(0, 16)
    b.write(0, 8)  # mapping 0
    b.write(1, 1)  # framing
    return b.bytes()


def audio_packet(lfsr):
    b = Bits()
    b.write(0, 1)  # audio packet; one mode, so no mode bits; short block, so no window flags
    for _ in range(CHANNELS):
        b.write(1, 1)  # floor in use
        b.write(FLOOR_Y, 6)
        b.write(FLOOR_Y, 6)
    # Residue, partition by partition: every channel's class, then every channel's values
    for _ in range(HALF // PARTITION):
        for _ in range(CHANNELS):
            b.write(1, 1)  # class 1
        for _ in range(CHANNELS * PARTITION):
            lfsr = (lfsr >> 1) ^ (0xB400 if lfsr & 1 else 0)
            b.write(lfsr & 1, 1)
    return b.bytes(), lfsr


def crc32(data):
    crc = 0
    for byte in data:
        crc ^= byte << 24
        for _ in range(8):
            crc = ((crc << 1) ^ 0x04C11DB7) if crc & 0x80000000 else crc << 1
            crc &= 0xFFFFFFFF
    return crc


def page(packets, granule, sequence, flags):
    lacing = bytearray()
    for p in packets:
        n = len(p)
        while n >= 255:
            lacing.append(255)
            n -= 255
        lacing.append(n)
    assert len(lacing) <= 255
    header = b"OggS" + struct.pack("<BBqIIIB", 0, flags, granule, 0x5CA7E, sequence, 0, len(lacing)) + bytes(lacing)
    body = b"".join(packets)
    crc = crc32(header + body)
    return header[:22] + struct.pack("<I", crc) + header[26:] + body


def main(path):
    packets_needed = (FRAMES + HALF - 1) // HALF + 1  # the first packet only primes the overlap
    pages = [page([identification()], 0, 0, 0x02), page([comment(), setup()], 0, 1, 0)]
    lfsr = 0xACE1
    sent = 0
    while sent < packets_needed:
        batch = []
        for _ in range(min(PACKETS_PER_PAGE, packets_needed - sent)):
            packet, lfsr = audio_packet(lfsr)
            batch.append(packet)
        sent += len(batch)
        last = sent == packets_needed
        granule = FRAMES if last else (sent - 1) * HALF
        pages.append(page(batch, granule, len(pages), 0x04 if last else 0))
    with open(path, "wb") as f:
        f.write(b"".join(pages))
    print(f"{path}: {CHANNELS} channels, {RATE} Hz, {FRAMES} frames, {packets_needed} packets")


if __name__ == "__main__":
    main(sys.argv[1])
