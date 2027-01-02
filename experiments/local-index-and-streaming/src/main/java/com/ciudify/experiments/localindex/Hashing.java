package com.ciudify.experiments.localindex;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

/** SHA-256 of the observed stream and of its fixed-size physical blocks. */
public final class Hashing {
    public static final int DIGEST_BYTES = 32;
    /** Candidate block size of ADR-003. */
    public static final int DEFAULT_BLOCK_BYTES = 1 << 20;

    private Hashing() {
    }

    public enum Mode {
        NONE(false, false), GLOBAL(true, false), BLOCKS(false, true), GLOBAL_AND_BLOCKS(true, true);

        final boolean global;
        final boolean blocks;

        Mode(boolean global, boolean blocks) {
            this.global = global;
            this.blocks = blocks;
        }
    }

    static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java platform provides SHA-256", e);
        }
    }

    /**
     * Digests of the finalized blocks of a revision. Blocks start at multiples of {@code blockBytes};
     * only the last one may be shorter, and only when the whole revision was read.
     */
    public static final class BlockDigests {
        private final int blockBytes;
        private byte[] packed = new byte[64 * DIGEST_BYTES];
        private int count;
        private long coveredBytes;

        public BlockDigests(int blockBytes) {
            if (blockBytes <= 0) {
                throw new IllegalArgumentException("blockBytes must be positive");
            }
            this.blockBytes = blockBytes;
        }

        public void add(byte[] digest, int length) {
            if (length <= 0 || length > blockBytes || coveredBytes != (long) count * blockBytes) {
                throw new IllegalStateException("A block cannot follow a partial block");
            }
            if ((count + 1) * DIGEST_BYTES > packed.length) {
                packed = Arrays.copyOf(packed, packed.length * 2);
            }
            System.arraycopy(digest, 0, packed, count * DIGEST_BYTES, DIGEST_BYTES);
            count++;
            coveredBytes += length;
        }

        public int blockBytes() {
            return blockBytes;
        }

        public int count() {
            return count;
        }

        /** Evidence can be verified in [0, coveredBytes) and nowhere else. */
        public long coveredBytes() {
            return coveredBytes;
        }

        public byte[] digest(int block) {
            return Arrays.copyOfRange(packed, block * DIGEST_BYTES, (block + 1) * DIGEST_BYTES);
        }

        boolean matches(int block, MessageDigest computed) {
            return MessageDigest.isEqual(digest(block), computed.digest());
        }
    }

    static final class StreamHasher {
        private final MessageDigest global;
        private final MessageDigest block;
        private final BlockDigests digests;
        private int inBlock;

        StreamHasher(Mode mode, int blockBytes) {
            global = mode.global ? sha256() : null;
            block = mode.blocks ? sha256() : null;
            digests = new BlockDigests(blockBytes);
        }

        void update(byte[] bytes, int offset, int length) {
            if (global != null) {
                global.update(bytes, offset, length);
            }
            if (block == null) {
                return;
            }
            int from = offset;
            int remaining = length;
            while (remaining > 0) {
                int step = Math.min(remaining, digests.blockBytes() - inBlock);
                block.update(bytes, from, step);
                inBlock += step;
                from += step;
                remaining -= step;
                if (inBlock == digests.blockBytes()) {
                    finishBlock();
                }
            }
        }

        private void finishBlock() {
            digests.add(block.digest(), inBlock);
            inBlock = 0;
        }

        /** Closes the last partial block and returns the global digest. Only for a complete read. */
        byte[] complete() {
            if (inBlock > 0) {
                finishBlock();
            }
            return global == null ? null : global.digest();
        }

        /** Digests of the blocks finalized so far; an open block is never included. */
        BlockDigests digests() {
            return digests;
        }
    }
}
