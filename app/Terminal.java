package org.magicswitch;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.io.IOException;

public final class Terminal extends Activity {
    private final GuestSession session=GuestSession.INSTANCE;
    private final Handler ui=new Handler(Looper.getMainLooper());
    TextView output, status;
    EditText input;
    Button toggle,submit;
    ScrollView scroll;
    long revision=-1;
    int dp(int px){return Math.round(px*getResources().getDisplayMetrics().density);}
    TextView label(String name,int size,int color){
        TextView t=new TextView(this); t.setText(name);t.setTextColor(color);t.setTextSize(size);
        t.setPadding(dp(6),dp(10),dp(6),dp(10));return t;
    }
    void error(Exception e){Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show();}
    boolean admin;
    void startGuest(){
        try{
            int level=getSystemService(BatteryManager.class).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
            if(level<20||getSystemService(PowerManager.class).getCurrentThermalStatus()>=3)
                throw new IOException("Проверьте заряд и температуру");
            session.start(this,admin);
        }catch(IOException e){error(e);}
    }
    void sendLine(){
        try{session.send(input.getText().toString());input.setText("");}
        catch(IOException e){error(e);}
    }
    void keys(String text){
        try{session.keys(text);}catch(IOException e){error(e);}
    }
    void addKey(LinearLayout bar,String caption,String code){
        Button b=new Button(this);
        b.setText(caption);b.setAllCaps(false);b.setMinWidth(0);b.setMinimumWidth(0);
        b.setOnClickListener(v->keys(code));
        bar.addView(b);
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event){
        if(session.state()==Images.State.RUNNING && event.getAction()==KeyEvent.ACTION_DOWN){
            int code=event.getKeyCode();
            if(event.isCtrlPressed() && code>=KeyEvent.KEYCODE_A && code<=KeyEvent.KEYCODE_Z){
                keys(Character.toString((char)(code-KeyEvent.KEYCODE_A+1)));return true;
            }
            if(!input.hasFocus()){
                String data=null;
                switch(code){
                    case KeyEvent.KEYCODE_DPAD_UP:data="\033[A";break;
                    case KeyEvent.KEYCODE_DPAD_DOWN:data="\033[B";break;
                    case KeyEvent.KEYCODE_DPAD_RIGHT:data="\033[C";break;
                    case KeyEvent.KEYCODE_DPAD_LEFT:data="\033[D";break;
                    case KeyEvent.KEYCODE_DEL:data="\177";break;
                    case KeyEvent.KEYCODE_ENTER:data="\r";break;
                    case KeyEvent.KEYCODE_ESCAPE:data="\033";break;
                    case KeyEvent.KEYCODE_TAB:data="\t";break;
                    default:
                        int c=event.getUnicodeChar();
                        if(c>0 && Character.isValidCodePoint(c))data=new String(Character.toChars(c));
                }
                if(data!=null){keys(data);return true;}
            }
        }
        return super.dispatchKeyEvent(event);
    }
    final Runnable update=new Runnable(){
        public void run(){
            long next=session.revision();
            if(revision!=next){
                revision=next;
                boolean running=session.state()==Images.State.RUNNING;
                status.setText(session.state().name()+"   /   "+(GuestSession.bench()?"AVD · QEMU user":"ARM64 · native"));
                toggle.setText(session.active()?"Остановить":"Запустить");
                submit.setEnabled(running);
                input.setEnabled(running);
                output.setText(session.text().replace("\r\n","\n"));
                scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));
            }
            ui.postDelayed(this,200);
        }
    };
    public void onCreate(Bundle b){
        super.onCreate(b);
        admin=getIntent().getBooleanExtra("admin",false);
        LinearLayout page=new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);page.setFitsSystemWindows(true);
        page.setBackgroundColor(Color.BLACK);page.setPadding(dp(12),dp(32),dp(12),dp(38));
        page.addView(label(admin?"Debian 13   /   UID 0":"Debian 13   /   PTY 80×24",23,Color.WHITE));
        status=label("",15,0xff80efd5);page.addView(status);
        scroll=new ScrollView(this);scroll.setBackgroundColor(0xff10151c);
        output=label("",14,0xffddece9);output.setTypeface(Typeface.MONOSPACE);
        output.setTextIsSelectable(true);scroll.addView(output);
        page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        HorizontalScrollView shortcuts=new HorizontalScrollView(this);
        LinearLayout bar=new LinearLayout(this);
        shortcuts.addView(bar);
        addKey(bar,"Ctrl+C","\003");addKey(bar,"Ctrl+D","\004");addKey(bar,"Tab","\t");
        addKey(bar,"Esc","\033");addKey(bar,"↑","\033[A");addKey(bar,"↓","\033[B");
        addKey(bar,"←","\033[D");addKey(bar,"→","\033[C");addKey(bar,"⌫","\177");
        page.addView(shortcuts);
        LinearLayout entry=new LinearLayout(this);
        input=new EditText(this);input.setSingleLine(true);input.setSaveEnabled(false);input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);input.setHint("Команда");
        input.setTypeface(Typeface.MONOSPACE);input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setOnEditorActionListener((v,id,key)->{if(id==EditorInfo.IME_ACTION_SEND||id==EditorInfo.IME_NULL){sendLine();return true;}return false;});
        entry.addView(input,new LinearLayout.LayoutParams(0,-2,1));
        submit=new Button(this);submit.setText("Ввод");submit.setOnClickListener(v->sendLine());
        entry.addView(submit);page.addView(entry);
        Button raw=new Button(this);raw.setText("Без ↵");raw.setAllCaps(false);
        raw.setOnClickListener(v->{try{session.keys(input.getText().toString());input.setText("");}catch(IOException e){error(e);}});
        entry.addView(raw);
        toggle=new Button(this);toggle.setOnClickListener(v->{
            if(session.active()){session.stop();return;}
            new AlertDialog.Builder(this).setTitle(admin?"Запустить Debian с UID 0?":"Открыть сеанс Debian?")
                .setMessage(admin?"Отдельный записываемый rootfs в /data/local/magicswitch останется после удаления APK. Для первого запуска загрузите архив Debian 13 slim. Общие UID 0, сеть и PID с Android. DNS 1.1.1.1 и 9.9.9.9. Нет общей квоты. Только для доверенного ПО и стенда.": "Только для отдельного стенда. Для изоляции нужен root. Сеть выключена, корень только для чтения. /home сохраняется в приложении без общей квоты, /tmp очищается при выходе. PID и IPC общие с Android.")
                .setNegativeButton("Отмена",null).setPositiveButton("Запустить",(d,w)->startGuest()).show();
        });
        page.addView(toggle);
        setContentView(page);
    }
    protected void onResume(){super.onResume();ui.post(update);}
    protected void onPause(){ui.removeCallbacks(update);super.onPause();}
    protected void onDestroy(){if(isFinishing())session.stop();super.onDestroy();}
}
