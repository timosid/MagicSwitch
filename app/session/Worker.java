package org.magicswitch.sessionlab;

import android.app.Service;
import android.content.Intent;
import android.os.*;

public final class Worker extends Service {
    @Override public IBinder onBind(Intent intent) {
        return new Messenger(new Handler(getMainLooper(), request -> {
            if (request.what == 1 && request.replyTo != null) {
                try {
                    request.replyTo.send(Message.obtain(null, 2, android.os.Process.myUid(), 0));
                } catch (RemoteException disconnected) {
                    stopSelf();
                }
            }
            return true;
        })).getBinder();
    }
}
