package com.martinmimigames.simplefileexplorer;

import android.os.Bundle;

/**
 * The archive viewer: the normal folder view (list, selection bar, menus, popups) running in its own
 * window over an unpacked copy of one archive. All the archive logic lives in ArchiveMode.
 */
public class ArchiveActivity extends MainActivity {
    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (isFinishing() && archive != null) archive.cleanup();
    }
}
