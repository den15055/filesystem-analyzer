package ru.sut.filesystem;

import com.sun.jna.Library;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.win32.StdCallLibrary;
import java.nio.file.Path;

final class Allocation {
    private static final long UNKNOWN = -1;
    private static final int AT_FDCWD = -100, AT_SYMLINK_NOFOLLOW = 0x100;
    private static final int STATX_BLOCKS = 0x400, STATX_TYPE = 1;

    public interface LibC extends Library {
        int statx(int dirfd, String path, int flags, int mask, Pointer result);
    }

    public interface Kernel extends StdCallLibrary {
        int GetFileAttributesW(WString path);
        Pointer CreateFileW(WString path, int access, int share, Pointer security,
                            int disposition, int flags, Pointer template);
        int GetFileInformationByHandleEx(Pointer handle, int type, Pointer data, int length);
        int CloseHandle(Pointer handle);
    }

    private static final class Linux { static final LibC C = Native.load("c", LibC.class); }
    private static final class Windows { static final Kernel K = Native.load("kernel32", Kernel.class); }

    private Allocation() {}

    static boolean reparsePoint(Path path) {
        if (!Platform.isWindows()) return false;
        try {
            int flags = Windows.K.GetFileAttributesW(windowsPath(path));
            return flags != -1 && (flags & 0x400) != 0;
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    static long bytes(Path path) {
        try {
            if (Platform.isLinux()) return linuxBytes(path);
            if (Platform.isWindows()) return windowsBytes(path);
        } catch (RuntimeException | LinkageError e) {
            // Отсутствие платформенного метода не мешает чтению остальных атрибутов.
        }
        return UNKNOWN;
    }

    private static long linuxBytes(Path path) {
        try (Memory info = new Memory(256)) {
            int result = Linux.C.statx(AT_FDCWD, path.toString(), AT_SYMLINK_NOFOLLOW,
                    STATX_BLOCKS | STATX_TYPE, info);
            if (result != 0 || (info.getInt(0) & (STATX_BLOCKS | STATX_TYPE)) != (STATX_BLOCKS | STATX_TYPE)
                    || (info.getShort(28) & 0170000) != 0100000) return UNKNOWN;
            long blocks = info.getLong(48);
            return blocks < 0 ? UNKNOWN : Math.multiplyExact(blocks, 512L);
        }
    }

    private static long windowsBytes(Path path) {
        Kernel api = Windows.K;
        // FILE_READ_ATTRIBUTES, общий доступ на чтение/запись/удаление, OPEN_EXISTING.
        Pointer handle = api.CreateFileW(windowsPath(path), 0x80, 7, null, 3, 0x00200000, null);
        long value = Pointer.nativeValue(handle);
        if (value == 0 || value == -1L || (Native.POINTER_SIZE == 4 && value == 0xffffffffL))
            return UNKNOWN;
        try (Memory info = new Memory(24)) {
            // FileStandardInfo: первые восемь байтов содержат AllocationSize.
            if (api.GetFileInformationByHandleEx(handle, 1, info, 24) == 0) return UNKNOWN;
            return Math.max(UNKNOWN, info.getLong(0));
        } finally {
            api.CloseHandle(handle);
        }
    }

    private static WString windowsPath(Path file) {
        String path = file.toAbsolutePath().normalize().toString();
        if (path.startsWith("\\\\?\\")) return new WString(path);
        return new WString(path.startsWith("\\\\") ? "\\\\?\\UNC\\" + path.substring(2) : "\\\\?\\" + path);
    }
}
