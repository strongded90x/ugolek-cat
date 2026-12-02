package app.ugolek;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.LinkedHashMap;

public class MainActivity extends Activity {
    static final int BG = 0xFFF9F6F0, CARD = 0xFFF0E7D8, TEXT = 0xFF2B2420, DIM = 0xFF8A7A6C, ACCENT = 0xFF40675E;
    static final int OK = 0xFF2E9E5B, MISS = 0xFFD9502B;

    static final LinkedHashMap<String, String> DESCR = new LinkedHashMap<>();

    static {
        DESCR.put("sit_front", "сидит прямо (базовый idle)");
        DESCR.put("sit_side", "сидит боком / вполоборота");
        DESCR.put("walk_side", "идёт боком (основная ходьба)");
        DESCR.put("walk_front", "идёт / крадётся вперёд");
        DESCR.put("sleep_curl", "спит калачиком");
        DESCR.put("stretch_up", "потягивается");
        DESCR.put("play_back", "на спине, лапки вверх");
        DESCR.put("hiss_arch", "взъерошилась / шипит");
        DESCR.put("drag_hang", "висит, когда тащат пальцем");
        DESCR.put("in_box", "в коробке / укрытии");
        DESCR.put("tail_curve", "отдельный хвост");
    }

    private SharedPreferences prefs;
    private float density;
    private final Handler h = new Handler(Looper.getMainLooper());
    private TextView mainBtn, callBtn, status, assetsSummary, configInfo;
    private LinearLayout spriteList;
    private PreviewView preview;
    private SpriteRig rig;
    private String importKey;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = Prefs.get(this);
        density = getResources().getDisplayMetrics().density;
        if (getIntent().hasExtra("debugState")) { forwardDebug(getIntent()); finish(); return; }
        getWindow().getDecorView().setBackgroundColor(BG);
        WindowInsetsController ic = getWindow().getInsetsController();
        if (ic != null) {
            int f = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            ic.setSystemBarsAppearance(f, f);
        }
        rig = SpriteRig.load(this, 1400);
        setContentView(build());
        refreshSprites();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent.hasExtra("debugState")) { forwardDebug(intent); moveTaskToBack(true); }
    }

    private void forwardDebug(Intent i) {
        if (!CatService.running) return;
        startService(new Intent(this, CatService.class).setAction(CatService.ACT_DEBUG)
                .putExtra("state", i.getIntExtra("debugState", -1)));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mainBtn == null) return;
        refresh();
        preview.start();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (preview != null) preview.stop();
    }

    private int dp(float v) { return Math.round(v * density); }

    // ------------------------------------------------------------------ UI

    private View build() {
        ScrollView sv = new ScrollView(this);
        sv.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return WindowInsets.CONSUMED;
        });
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(14), dp(20), dp(28));
        sv.addView(col);

        TextView title = text(Prefs.name(prefs), 30, TEXT, true);
        title.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        col.addView(title);
        col.addView(text("Погладь кошку или предложи ей игру", 14, DIM, false));

        preview = new PreviewView(this);
        preview.setBackground(round(CARD, dp(24)));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, dp(180));
        plp.topMargin = dp(16);
        col.addView(preview, plp);
        TextView hint = text("Коснись кошки — она покажет животик", 12, DIM, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(6), 0, 0);
        col.addView(hint);

        mainBtn = button("", true);
        mainBtn.setOnClickListener(v -> onMain());
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, dp(58));
        mlp.topMargin = dp(16);
        col.addView(mainBtn, mlp);
        status = text("", 13, DIM, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, dp(8), 0, 0);
        col.addView(status);
        callBtn = button("📣  Позвать", false);
        callBtn.setOnClickListener(v -> send(CatService.ACT_CALL));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, dp(50));
        clp.topMargin = dp(10);
        col.addView(callBtn, clp);

        LinearLayout actions = new LinearLayout(this);
        col.addView(actions);
        sceneButton(actions,"📦  Коробка","cat.BOX");
        sceneButton(actions,"🍂  На улицу","cat.OUT");
        col.addView(section("Любопытство"));
        col.addView(seek(Prefs.MISCHIEF,0,100,50));
        col.addView(toggle("Самостоятельные прогулки","outside",true));
        col.addView(toggle("Игры с коробками","boxes",true));
        col.addView(toggle("Следы после улицы",Prefs.PRINTS,true));
        // ---- settings
        col.addView(section("Как зовут"));
        EditText name = new EditText(this);
        name.setText(prefs.getString(Prefs.NAME, "Ночка"));
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        name.setTextColor(TEXT);
        name.setBackground(round(CARD, dp(14)));
        name.setPadding(dp(14), dp(12), dp(14), dp(12));
        name.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) {
                prefs.edit().putString(Prefs.NAME, s.toString()).apply();
                title.setText(Prefs.name(prefs));
            }
        });
        col.addView(name);
        col.addView(section("Размер"));
        col.addView(seek(Prefs.SIZE, 50, 160, 100));
        col.addView(section("Настройки"));
        col.addView(toggle("Звуки (мяу, мурчание)", Prefs.SOUND, true));
        LinearLayout extras=new LinearLayout(this);
        extras.setOrientation(LinearLayout.VERTICAL);
        extras.setVisibility(View.GONE);
        TextView studio=button("Мастерская рисунков  ▾",false);
        col.addView(studio,new LinearLayout.LayoutParams(-1,dp(46)));
        col.addView(extras);
        studio.setOnClickListener(v->extras.setVisibility(extras.getVisibility()==View.GONE?View.VISIBLE:View.GONE));
        // ---- sprites
        extras.addView(section("Спрайты"));
        assetsSummary = text("", 14, TEXT, true);
        extras.addView(assetsSummary);
        TextView where = text("Нажмите «Выбрать», чтобы взять PNG с прозрачным фоном из галереи или «Загрузок». "
                + "Можно и через ПК: положить файлы в assets/cat/ проекта или скопировать на телефон в "
                + "Android/data/app.ugolek/files/cat/.", 12, DIM, false);
        where.setPadding(0, dp(4), 0, dp(8));
        where.setLineSpacing(0, 1.15f);
        extras.addView(where);
        spriteList = new LinearLayout(this);
        spriteList.setOrientation(LinearLayout.VERTICAL);
        extras.addView(spriteList);

        extras.addView(toggle("Показывать опорные точки (pivot/grab)", Prefs.DEBUG, false));

        configInfo = text("", 12, DIM, false);
        configInfo.setPadding(0, dp(10), 0, 0);
        extras.addView(configInfo);
        TextView reload = button("🔄  Перечитать cat_rig.json и картинки", false);
        reload.setOnClickListener(v -> reloadAll(true));
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, dp(48));
        rl.topMargin = dp(8);
        extras.addView(reload, rl);

        TextView help = text("Как играть:\n"
                + "• Тап — погладить (переворачивается на спину, мурчит)\n"
                + "• Долгое нажатие или потянуть — взять за шкирку; отпустить — рассердится\n"
                + "• Встряхнуть телефон — зашипит\n"
                + "• «Домой» в уведомлении убирает кошку с экрана", 13, DIM, false);
        help.setLineSpacing(0, 1.25f);
        help.setPadding(dp(16), dp(14), dp(16), dp(14));
        help.setBackground(round(CARD, dp(16)));
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, -2);
        hl.topMargin = dp(22);
        col.addView(help, hl);
        return sv;
    }

    private void refreshSprites() {
        spriteList.removeAllViews();
        int found = 0, required = 0, requiredFound = 0;
        for (SpriteRig.Sprite s : rig.sprites.values()) {
            if (s.present()) found++;
            if (!s.optional) { required++; if (s.present()) requiredFound++; }
            spriteList.addView(spriteRow(s));
        }
        assetsSummary.setText("Найдено " + found + " из " + rig.sprites.size()
                + " (обязательных " + requiredFound + " из " + required + ")");
        assetsSummary.setTextColor(requiredFound == required ? OK : MISS);
        String cfg = rig.error != null ? "⚠ " + rig.error
                : "Конфиг: " + (rig.configSource.equals("assets") ? "assets/cat_rig.json (из APK)" : rig.configSource);
        configInfo.setText(cfg);
    }

    private View spriteRow(SpriteRig.Sprite s) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(8), dp(10));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22000000), round(CARD, dp(14)), null));
        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        TextView n = text(s.file + (s.optional ? "  · необязательный" : ""), 14, TEXT, true);
        txt.addView(n);
        String d = DESCR.containsKey(s.key) ? DESCR.get(s.key) : s.key;
        TextView st = text(s.present() ? "✓ " + d + " — " + s.source : "✗ " + d + " — нет файла", 12,
                s.present() ? OK : (s.optional ? DIM : MISS), false);
        txt.addView(st);
        row.addView(txt, new LinearLayout.LayoutParams(0, -2, 1));
        TextView pick = button("Выбрать", false);
        pick.setTextSize(13);
        pick.setOnClickListener(v -> pickImage(s.key));
        row.addView(pick, new LinearLayout.LayoutParams(dp(96), dp(40)));
        row.setOnClickListener(v -> preview.show(s.key));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(8);
        row.setLayoutParams(lp);
        return row;
    }

    private void pickImage(String key) {
        importKey = key;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        startActivityForResult(i, 7);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != 7 || res != RESULT_OK || data == null || data.getData() == null || importKey == null) return;
        SpriteRig.Sprite s = rig.sprite(importKey);
        if (s == null) return;
        Uri uri = data.getData();
        File out = new File(SpriteRig.userDir(this), s.file);
        //noinspection ResultOfMethodCallIgnored
        out.getParentFile().mkdirs();
        try (InputStream in = getContentResolver().openInputStream(uri); OutputStream os = new FileOutputStream(out)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            Toast.makeText(this, "Сохранено как " + s.file, Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Не удалось: " + e.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }
        String key = importKey;
        reloadAll(false);
        preview.show(key);
    }

    private void reloadAll(boolean toast) {
        rig = SpriteRig.load(this, 1400);
        preview.setRig(rig);
        refreshSprites();
        prefs.edit().putInt(Prefs.REV, prefs.getInt(Prefs.REV, 0) + 1).apply();
        if (toast) Toast.makeText(this, rig.error == null ? "Перечитано" : rig.error, Toast.LENGTH_SHORT).show();
    }

    private View seek(String key, int min, int max, int def) {
        SeekBar s = new SeekBar(this);
        s.setMin(min);
        s.setMax(max);
        s.setProgress(prefs.getInt(key, def));
        s.setProgressTintList(ColorStateList.valueOf(ACCENT));
        s.setThumbTintList(ColorStateList.valueOf(ACCENT));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean user) { }
            public void onStartTrackingTouch(SeekBar sb) { }
            public void onStopTrackingTouch(SeekBar sb) { prefs.edit().putInt(key, sb.getProgress()).apply(); }
        });
        return s;
    }

    private View toggle(String label, String key, boolean def) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextColor(TEXT);
        s.setTextSize(15);
        s.setChecked(prefs.getBoolean(key, def));
        s.setPadding(0, dp(8), 0, dp(8));
        s.setThumbTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{ACCENT, 0xFFDDD2C4}));
        s.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{0x88FF7A4D, 0x33000000}));
        s.setOnCheckedChangeListener((b, on) -> {
            prefs.edit().putBoolean(key, on).apply();
            if (Prefs.DEBUG.equals(key)) preview.invalidate();
        });
        return s;
    }

    private TextView section(String s) {
        TextView t = text(s.toUpperCase(), 12, DIM, true);
        t.setLetterSpacing(0.12f);
        t.setPadding(0, dp(22), 0, dp(8));
        return t;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    private GradientDrawable round(int color, int r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(r);
        return g;
    }

    private TextView button(String s, boolean primary) {
        TextView t = text(s, primary ? 17 : 15, primary ? 0xFFFFFFFF : TEXT, true);
        t.setGravity(Gravity.CENTER);
        GradientDrawable g = round(primary ? ACCENT : CARD, dp(29));
        if (!primary) g.setStroke(dp(1), 0x22000000);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33000000), g, null));
        return t;
    }

    // ------------------------------------------------------------------ overlay control

    private void refresh() {
        boolean run = CatService.running;
        String n = Prefs.name(prefs);
        if (!Settings.canDrawOverlays(this)) {
            mainBtn.setText("Разрешить показ поверх окон");
            status.setText("Нужно включить «Поверх других приложений» для «" + getString(R.string.app_name) + "»");
        } else if (run) {
            mainBtn.setText("🏠  Позвать домой");
            status.setText(n + " сейчас гуляет по экрану");
        } else {
            mainBtn.setText("🐾  Выпустить на экран");
            status.setText(n + " появится поверх всех приложений");
        }
        callBtn.setAlpha(run ? 1f : 0.4f);
        callBtn.setEnabled(run);
    }

    private void onMain() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
            return;
        }
        if (CatService.running) {
            send(CatService.ACT_STOP);
        } else {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
            }
            startForegroundService(new Intent(this, CatService.class));
            moveTaskToBack(true);
        }
        h.postDelayed(this::refresh, 400);
    }

    private void sceneButton(LinearLayout row,String label,String action){
        TextView button=button(label,false);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(50),1);
        lp.setMargins(dp(2),dp(8),dp(2),0);row.addView(button,lp);
        button.setOnClickListener(v->{
            if(!Settings.canDrawOverlays(this)){onMain();return;}
            startForegroundService(new Intent(this,CatService.class).setAction(action));
            moveTaskToBack(true);
        });
    }

    private void send(String action) {
        if (!CatService.running) return;
        startService(new Intent(this, CatService.class).setAction(action));
        h.postDelayed(this::refresh, 400);
    }

    // ------------------------------------------------------------------ preview (sprites only)

    final class PreviewView extends View implements Choreographer.FrameCallback {
        private SpriteRig r = rig;
        private String key = "sit_front";
        private boolean on;
        private long last;
        private float t, popT = 1f;
        private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);

        PreviewView(Context c) {
            super(c);
            label.setColor(DIM);
            label.setTextSize(11 * density);
        }

        void setRig(SpriteRig nr) { r = nr; invalidate(); }

        void show(String k) { key = k; popT = 0f; invalidate(); }

        void start() {
            if (on) return;
            on = true;
            last = 0;
            Choreographer.getInstance().postFrameCallback(this);
        }

        void stop() { on = false; }

        @Override
        public void doFrame(long nanos) {
            if (!on) return;
            float dt = last == 0 ? 0.016f : Math.min(0.05f, (nanos - last) / 1e9f);
            last = nanos;
            t += dt;
            popT = Math.min(1f, popT + dt / 0.16f);
            invalidate();
            Choreographer.getInstance().postFrameCallback(this);
        }

        @Override
        protected void onDraw(Canvas c) {
            SpriteRig.Sprite s = r.sprite(key);
            if (s == null) return;
            float pad = 22 * density;
            float maxH = getHeight() - pad * 2, maxW = getWidth() - pad * 2;
            float hgt = maxH, wid = hgt * s.ratio();
            if (wid > maxW) { wid = maxW; hgt = wid / s.ratio(); }
            if (s.gait != null) s.gait.phase = (t * 1.55f) % 1f;
            float breath = (float) Math.sin(t * 2 * Math.PI / 3.2f) * 0.004f;
            float pop = 0.92f + 0.08f * popT;
            float ax = getWidth() / 2f + (s.pivotX - 0.5f) * wid, ay = getHeight() / 2f - hgt / 2f + s.pivotY * hgt;
            boolean dbg = prefs.getBoolean(Prefs.DEBUG, false);
            r.draw(c, s, ax, ay, s.pivotX, s.pivotY, wid, hgt, 0f,
                    (1f - breath * 0.5f) * pop, (1f + breath) * pop,
                    r.tailSwing * (float) Math.sin(t * 2 * Math.PI / Math.max(0.2f, r.tailPeriod)), dbg, density);
            if (dbg) c.drawText(key + (s.present() ? "" : "  (заглушка)"), 12 * density, getHeight() - 10 * density, label);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                show(key.equals("play_back") ? "sit_front" : "play_back");
                performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
            }
            return true;
        }
    }
}
