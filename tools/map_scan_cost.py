"""Quantify the server-side map scan cost of ExactColorComputer / ServerMapSync.

Pure arithmetic on the same formulas the mod uses, so the numbers below are exact:
  - the padded chunk window that computeAndCache() force-loads / requires loaded
  - the distinct chunks the 128x128 scan actually samples (one column per `stride` blocks)
  - the block-state lookups the scan performs per map (138..142 of ExactColorComputer)
"""

SIZE = 128


def scan_columns(center, scale):
    """The (x, z) columns ExactColorComputer.compute() actually samples."""
    base = center >> scale
    out = []
    for j in range(SIZE):
        for i in range(SIZE):
            out.append(((base + i - 64) << scale, (base + j - 64) << scale))
    return out


def main():
    print("scale | padded chunk window | load+require calls | distinct chunks sampled | scan columns")
    for scale in range(5):
        stride = 1 << scale
        half = 64 * stride
        center = 0  # best case: a map centred on a chunk-aligned origin
        min_cx = (center - half) >> 4
        max_cx = (center + half) >> 4
        span_cx = max_cx - min_cx + 1
        padded = (span_cx + 2) ** 2

        cols = scan_columns(center, scale)
        chunks = {(x >> 4, z >> 4) for x, z in cols}
        # x/z extent of the samples, in chunks
        xs = [c[0] for c in cols]
        zs = [c[1] for c in cols]
        extent = ((max(xs) >> 4) - (min(xs) >> 4) + 1, (max(zs) >> 4) - (min(zs) >> 4) + 1)

        print("%5d | %19d | %18d | %23d | %12d" % (
            scale, padded, padded, len(chunks), len(cols)))
        print("      |   chunk span %dx%d, sampled extent %dx%d" % (
            span_cx, span_cx, extent[0], extent[1]))

    print()
    print("Per-map block-state lookups in the worst case (vertical scan from")
    print("WORLD_SURFACE+2 all the way down to minY, i.e. an empty column):")
    print("  16384 columns * ~386 blocks = %d getBlockState calls" % (16384 * 386))
    print("Typical terrain (a few blocks down to the first drawn block) is ~%d calls."
          % (16384 * 3))
    print()
    print("For a row of framed maps all visible to one player (e.g. 25 maps):")
    for scale in range(5):
        stride = 1 << scale
        half = 64 * stride
        span_cx = ((half) >> 4) * 2 + 1
        padded = (span_cx + 2) ** 2
        print("  scale %d: %d maps * %d chunk load+require calls = %d"
              % (scale, 25, padded, 25 * padded))


if __name__ == "__main__":
    main()
