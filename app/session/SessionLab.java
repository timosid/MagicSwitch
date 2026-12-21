package org.magicswitch.sessionlab;

import android.app.Activity;
import android.content.*;
import android.os.*;
import android.widget.*;
import java.io.*;

public final class SessionLab extends Activity {
    private final Handler timer = new Handler(Looper.getMainLooper());
    private ServiceConnection active;
    private Button action;
    private TextView status;

    private TextView line(LinearLayout list, String text, int size, int color) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setPadding(0,20,0,20);
        list.addView(v);
        return v;
    }
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.setBackgroundColor(0xff000000);
        scroll.setFitsSystemWindows(true);
        int p = (int)(24 * getResources().getDisplayMetrics().density);
        list.setPadding(p,2*p,p,2*p);
        scroll.addView(list);
        setContentView(scroll);
        line(list,"MAGICSWITCH    /    0.5.5-dev",14,0xff85efcd);
        line(list,"Session Lab",32,-1);
        line(list,Build.MODEL+"   ·   Android "+Build.VERSION.RELEASE+"\nUID приложения  "+android.os.Process.myUid(),17,0xffcccccc);
        status = line(list,"Проверка отдельного UID",18,0xff85efcd);
        action = new Button(this);
        action.setText("Проверить процесс");
        list.addView(action);
        action.setOnClickListener(v -> {
            if (active == null) startCheck();
            else finishCheck("Отключено");
        });
        line(list,"Chroot на телефоне заблокирован",19,0xffffca80);
        line(list,"Проверка запускает изолированную службу Android без root. Она не запускает Debian и не подтверждает доступ к лимитам cgroup.",16,0xffcccccc);
        String controllers = "UNKNOWN";
        try (BufferedReader r = new BufferedReader(new FileReader("/sys/fs/cgroup/cgroup.controllers"))) {
            String s = r.readLine();
            if (s != null && !s.isEmpty()) controllers = s;
        } catch (IOException | SecurityException unavailable) { /* keep UNKNOWN */ }
        line(list,"Видимые контроллеры cgroup v2\n"+controllers,15,0xffaaaaaa);
    }
    private void startCheck() {
        ServiceConnection link = new ServiceConnection() {
            public void onServiceConnected(ComponentName n, IBinder binder) {
                if (active != this) return;
                Message query = Message.obtain(null,1);
                query.replyTo = new Messenger(new Handler(getMainLooper(), reply -> {
                    if (active != this || reply.what != 2) return true;
                    if (reply.sendingUid != reply.arg1 || reply.arg1 == android.os.Process.myUid()) {
                        finishCheck("Ошибка UID");
                    } else {
                        timer.removeCallbacksAndMessages(null);
                        status.setText("Отдельный UID подтверждён  "+reply.arg1);
                    }
                    return true;
                }));
                try { new Messenger(binder).send(query); }
                catch (RemoteException e) { onServiceDisconnected(n); }
            }
            public void onServiceDisconnected(ComponentName n) {
                if (active == this) finishCheck("Связь потеряна");
            }
            public void onBindingDied(ComponentName n) { onServiceDisconnected(n); }
        };
        try {
            if (!bindService(new Intent(this, Worker.class),link,BIND_AUTO_CREATE)) {
                unbindService(link);
                finishCheck("Служба недоступна");
                return;
            }
        } catch (SecurityException denied) {
            finishCheck("Доступ запрещён");
            return;
        }
        active = link;
        action.setText("Отключить");
        status.setText("Ожидание UID…");
        timer.postDelayed(() -> finishCheck("Истекло время проверки"),15000);
    }
    private void finishCheck(String text) {
        timer.removeCallbacksAndMessages(null);
        if (active != null) unbindService(active);
        active = null;
        status.setText(text);
        action.setText("Проверить процесс");
    }
    @Override protected void onStop() {
        if (active != null) finishCheck("Отключено");
        super.onStop();
    }
    @Override public void dump(String prefix, FileDescriptor fd, PrintWriter w, String[] args) {
        w.println(prefix+"SessionLab "+status.getText());
    }
}
