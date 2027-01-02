package com.ciudify.experiments.localindex;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Observable identity of a source file. Equal attributes are not proof of equal content.
 *
 * @param fileKey null when the filesystem does not provide one
 * @param changeTime Linux ctime, null when unavailable; unlike mtime an ordinary process cannot set it back
 */
public record SourceAttributes(String fileKey, long size, FileTime modified, FileTime changeTime, boolean regularFile) {

    /** Which attributes invalidate a revision. */
    public enum Policy {
        /** Attributes named by Architecture 5.2: file key, size and modification time. */
        BASIC,
        /** Also ctime. It detects a restored mtime, but chmod, rename or a new hard link change it too. */
        WITH_CHANGE_TIME
    }

    public static SourceAttributes capture(Path path) throws IOException {
        BasicFileAttributes basic = Files.readAttributes(path, BasicFileAttributes.class);
        FileTime ctime;
        try {
            ctime = (FileTime) Files.getAttribute(path, "unix:ctime");
        } catch (UnsupportedOperationException | IllegalArgumentException e) {
            ctime = null;
        }
        Object key = basic.fileKey();
        return new SourceAttributes(key == null ? null : key.toString(), basic.size(), basic.lastModifiedTime(),
                ctime, basic.isRegularFile());
    }

    /** Names of the attributes that differ. An attribute missing on either side is not compared. */
    public List<String> differences(SourceAttributes other, Policy policy) {
        List<String> changed = new ArrayList<>();
        if (fileKey != null && other.fileKey != null && !fileKey.equals(other.fileKey)) {
            changed.add("fileKey");
        }
        if (size != other.size) {
            changed.add("size");
        }
        if (!modified.equals(other.modified)) {
            changed.add("modified");
        }
        if (policy == Policy.WITH_CHANGE_TIME && changeTime != null && other.changeTime != null
                && !changeTime.equals(other.changeTime)) {
            changed.add("changeTime");
        }
        return changed;
    }

    /** Evidence this platform could not provide, to be reported rather than assumed. */
    public List<String> unavailable() {
        List<String> missing = new ArrayList<>();
        if (fileKey == null) {
            missing.add("fileKey");
        }
        if (changeTime == null) {
            missing.add("changeTime");
        }
        return missing;
    }
}
