package com.ciudify.experiments.localindex;

import com.ciudify.experiments.localindex.Hashing.BlockDigests;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.List;

/**
 * Positional retrieval of the observed revision. The digest of every block that intersects the request is
 * checked, and the returned bytes are copied from the very buffer that was checked.
 */
public final class EvidenceReader {
    private final Path path;
    private final ByteSource.Opener opener;
    private final SourceAttributes revision;
    private final BlockDigests blocks;
    private final SourceAttributes.Policy policy;
    private final int maxBytes;

    public EvidenceReader(Path path, RevisionReader.Result revision, SourceAttributes.Policy policy, int maxBytes) {
        this(path, ByteSource::file, revision.attributes(), revision.blocks(), policy, maxBytes);
    }

    EvidenceReader(Path path, ByteSource.Opener opener, SourceAttributes revision, BlockDigests blocks,
                   SourceAttributes.Policy policy, int maxBytes) {
        this.path = path;
        this.opener = opener;
        this.revision = revision;
        this.blocks = blocks;
        this.policy = policy;
        this.maxBytes = maxBytes;
    }

    /**
     * @param bytes          exact bytes of the range, or null when {@code code} is set
     * @param code           null when every returned byte was verified
     * @param changed        attributes that no longer match; empty when only a digest differs
     * @param blocksVerified blocks whose digest was computed for this request
     * @param bytesRead      bytes read from the source for this request
     */
    public record Evidence(byte[] bytes, Code code, List<String> changed, int blocksVerified, long bytesRead) {
        public boolean verified() {
            return code == null;
        }
    }

    public Evidence read(long start, long end) {
        if (start < 0 || end <= start) {
            return rejected(Code.INVALID_ARGUMENT);
        }
        if (end > blocks.coveredBytes()) {
            return rejected(Code.NOT_AVAILABLE);
        }
        if (end - start > maxBytes) {
            return rejected(Code.LIMIT_EXCEEDED);
        }
        List<String> changed;
        try {
            changed = revision.differences(SourceAttributes.capture(path), policy);
            if (!changed.isEmpty()) {
                return new Evidence(null, Code.SOURCE_CHANGED, changed, 0, 0);
            }
            return readVerified(start, end);
        } catch (IOException e) {
            return rejected(RevisionReader.codeOf(e));
        }
    }

    private Evidence readVerified(long start, long end) throws IOException {
        int blockBytes = blocks.blockBytes();
        byte[] target = new byte[(int) (end - start)];
        byte[] block = new byte[blockBytes];
        MessageDigest digest = Hashing.sha256();
        int verified = 0;
        long bytesRead = 0;
        try (ByteSource source = opener.open(path)) {
            for (long index = start / blockBytes; index * blockBytes < end; index++) {
                long blockStart = index * blockBytes;
                int length = (int) Math.min(blockBytes, blocks.coveredBytes() - blockStart);
                int read = ByteSource.readFully(source, ByteBuffer.wrap(block, 0, length), blockStart);
                bytesRead += read;
                if (read < length) {
                    return new Evidence(null, Code.SOURCE_CHANGED, List.of("size"), verified, bytesRead);
                }
                digest.update(block, 0, length);
                verified++;
                if (!blocks.matches((int) index, digest)) {
                    return new Evidence(null, Code.SOURCE_CHANGED, List.of(), verified, bytesRead);
                }
                long from = Math.max(start, blockStart);
                long to = Math.min(end, blockStart + length);
                System.arraycopy(block, (int) (from - blockStart), target, (int) (from - start), (int) (to - from));
            }
        }
        return new Evidence(target, null, List.of(), verified, bytesRead);
    }

    private static Evidence rejected(Code code) {
        return new Evidence(null, code, List.of(), 0, 0);
    }
}
