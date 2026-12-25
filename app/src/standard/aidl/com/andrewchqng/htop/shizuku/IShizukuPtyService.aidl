package com.andrewchqng.htop.shizuku;

import android.os.ParcelFileDescriptor;
import com.andrewchqng.htop.shizuku.IShizukuPtyCallback;

interface IShizukuPtyService {
    boolean start(
        String command,
        in String[] envp,
        int rows,
        int cols,
        int xpixel,
        int ypixel,
        in ParcelFileDescriptor stdinRead,
        in ParcelFileDescriptor stdoutWrite,
        IShizukuPtyCallback callback
    ) = 1;
    void resize(int rows, int cols, int xpixel, int ypixel) = 2;
    void setPaused(boolean paused) = 3;
    void stopSession() = 4;
    String readProcessCommand(int pid) = 5;
    void destroy() = 16777114;
}
