package com.z2ron.power;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.DhcpInfo;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * z2roN Power (Android) - PC 를 이름·MAC 으로 등록해 스위치로 켜기(Wake-on-LAN) / 끄기.
 *  켜기 : 이 폰에서 직접 매직패킷 전송 (같은 공유기 Wi-Fi)
 *  끄기 : Windows 의 z2roN_Power 프로그램(서버)에 요청 (설정에서 서버 주소 입력)
 *  상태 : 등록한 IP 로 연결 확인(응답하면 켜짐)
 */
public class MainActivity extends Activity {
    static final int C_ACC = Color.parseColor("#8A63E0");
    static final int C_OK = Color.parseColor("#2E9D62");
    static final int C_BG = Color.parseColor("#F6F2FD");

    static class Pc { String id, name = "", mac = "", ip = "", group = ""; }

    final List<Pc> pcs = new ArrayList<>();
    final Map<String, Boolean> up = new HashMap<>();
    final Map<String, String> busy = new HashMap<>();       // id -> on/off
    final Map<String, Long> busyT = new HashMap<>();
    final ExecutorService ex = Executors.newFixedThreadPool(8);
    final Handler h = new Handler(Looper.getMainLooper());
    SharedPreferences sp;
    ListView lv; Adapter ad; TextView info;
    String cookie = null;
    boolean running = true;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = getSharedPreferences("z2ron_power", MODE_PRIVATE);
        load();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(C_BG);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL); bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Color.parseColor("#C9B6F5")); bar.setPadding(dp(16), dp(30), dp(8), dp(10));
        TextView t = new TextView(this); t.setText("z2roN PC 전원"); t.setTextSize(19); t.setTypeface(null, Typeface.BOLD); t.setTextColor(Color.parseColor("#3A2570"));
        bar.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        bar.addView(btn("➕", new View.OnClickListener() { public void onClick(View v) { editDialog(null); } }));
        bar.addView(btn("🔄", new View.OnClickListener() { public void onClick(View v) { refresh(true); } }));
        bar.addView(btn("⚙", new View.OnClickListener() { public void onClick(View v) { menu(); } }));
        root.addView(bar);
        info = new TextView(this); info.setPadding(dp(16), dp(6), dp(16), dp(6)); info.setTextSize(12); info.setTextColor(Color.parseColor("#6B7A8C"));
        root.addView(info);
        lv = new ListView(this); lv.setDividerHeight(0); lv.setPadding(dp(10), 0, dp(10), dp(10)); lv.setClipToPadding(false);
        ad = new Adapter(); lv.setAdapter(ad);
        root.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
        updateInfo();
    }

    @Override protected void onResume() { super.onResume(); running = true; loop(); }
    @Override protected void onPause() { super.onPause(); running = false; }

    void loop() {
        if (!running) return;
        refresh(false);
        h.postDelayed(new Runnable() { public void run() { loop(); } }, 8000);
    }

    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }
    Button btn(String s, View.OnClickListener l) {
        Button b = new Button(this); b.setText(s); b.setTextSize(17); b.setBackgroundColor(Color.TRANSPARENT); b.setMinWidth(dp(44)); b.setMinimumWidth(dp(44)); b.setOnClickListener(l); return b;
    }
    void toast(final String s) { runOnUiThread(new Runnable() { public void run() { Toast.makeText(MainActivity.this, s, Toast.LENGTH_LONG).show(); } }); }
    void updateInfo() {
        String s = sp.getString("srv", "");
        info.setText(pcs.isEmpty() ? "➕ 로 PC 를 등록하세요. (컴퓨터 이름 + MAC 주소 + IP)" :
                "스위치: 꺼진 PC → 켜기(이 폰이 신호 전송), 켜진 PC → 끄기" + (s.isEmpty() ? " (끄기는 ⚙ 에서 서버 설정 필요)" : "") + "\n길게 누르면 수정/삭제");
    }

    // ---------------- 저장 ----------------
    void load() {
        pcs.clear();
        try {
            JSONArray a = new JSONArray(sp.getString("pcs", "[]"));
            for (int i = 0; i < a.length(); i++) { JSONObject o = a.getJSONObject(i); Pc p = new Pc(); p.id = o.optString("id"); p.name = o.optString("name"); p.mac = o.optString("mac"); p.ip = o.optString("ip"); p.group = o.optString("group"); pcs.add(p); }
        } catch (Exception e) { }
    }
    String toJson() {
        JSONArray a = new JSONArray();
        try { for (Pc p : pcs) { JSONObject o = new JSONObject(); o.put("id", p.id); o.put("name", p.name); o.put("mac", p.mac); o.put("ip", p.ip); o.put("group", p.group); a.put(o); } } catch (Exception e) { }
        return a.toString();
    }
    void save() { sp.edit().putString("pcs", toJson()).apply(); ad.notifyDataSetChanged(); updateInfo(); }
    static String normMac(String m) {
        String s = m == null ? "" : m.replaceAll("[^0-9a-fA-F]", "").toUpperCase();
        if (s.length() != 12) return null;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 6; i++) { if (i > 0) b.append('-'); b.append(s, i * 2, i * 2 + 2); }
        return b.toString();
    }

    // ---------------- 목록 ----------------
    class Adapter extends BaseAdapter {
        public int getCount() { return pcs.size(); }
        public Object getItem(int i) { return pcs.get(i); }
        public long getItemId(int i) { return i; }
        public View getView(int i, View v, ViewGroup g) {
            final Pc p = pcs.get(i);
            LinearLayout row = new LinearLayout(MainActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(dp(12), dp(12), dp(12), dp(12));
            GradientDrawable bg = new GradientDrawable(); bg.setColor(Color.WHITE); bg.setCornerRadius(dp(14)); bg.setStroke(dp(1), Color.parseColor("#E0D8F0"));
            row.setBackground(bg);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); rp.setMargins(0, dp(6), 0, dp(2));
            row.setLayoutParams(rp);
            boolean isUp = Boolean.TRUE.equals(up.get(p.id)); String b = busy.get(p.id);
            LinearLayout col = new LinearLayout(MainActivity.this); col.setOrientation(LinearLayout.VERTICAL);
            TextView nm = new TextView(MainActivity.this);
            String st = b != null ? ("on".equals(b) ? "켜는 중..." : "끄는 중...") : (up.containsKey(p.id) ? (isUp ? "켜짐" : "꺼짐") : (p.ip.isEmpty() ? "IP 없음" : "확인 중"));
            nm.setText("● " + p.name + "   " + st); nm.setTextSize(16); nm.setTypeface(null, Typeface.BOLD);
            nm.setTextColor(b != null ? Color.parseColor("#E09A1F") : isUp ? C_OK : Color.parseColor("#4A5565"));
            TextView sub = new TextView(MainActivity.this);
            sub.setText((p.group.isEmpty() ? "" : "📁 " + p.group + " · ") + (p.ip.isEmpty() ? "" : p.ip + " · ") + "MAC " + (p.mac.isEmpty() ? "미등록" : p.mac)); sub.setTextSize(12); sub.setTextColor(Color.parseColor("#6B7A8C"));
            col.addView(nm); col.addView(sub);
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            Switch sw = new Switch(MainActivity.this); sw.setChecked(isUp || "on".equals(b)); sw.setEnabled(b == null);
            sw.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { toggle(p); } });
            row.addView(sw);
            row.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { editDialog(p); return true; } });
            return row;
        }
    }

    // ---------------- 켜기 / 끄기 ----------------
    void toggle(final Pc p) {
        final boolean isUp = Boolean.TRUE.equals(up.get(p.id));
        if (isUp) {
            new AlertDialog.Builder(this).setTitle(p.name).setMessage("이 PC 를 끌까요?")
                    .setPositiveButton("끄기", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { doOff(p); } })
                    .setNegativeButton("취소", null).show();
            ad.notifyDataSetChanged();
        } else {
            if (normMac(p.mac) == null) { toast("MAC 주소가 올바르지 않습니다. 길게 눌러 수정하세요."); ad.notifyDataSetChanged(); return; }
            doOn(p);
        }
    }
    void setBusy(Pc p, String v) { if (v == null) { busy.remove(p.id); busyT.remove(p.id); } else { busy.put(p.id, v); busyT.put(p.id, System.currentTimeMillis()); } runOnUiThread(new Runnable() { public void run() { ad.notifyDataSetChanged(); } }); }

    void doOn(final Pc p) {
        setBusy(p, "on");
        ex.execute(new Runnable() { public void run() {
            try {
                if (sp.getBoolean("rmt", false)) { serverAct(p, "on"); return; }
                int n = wake(p); toast(p.name + ": 켜기 신호를 보냈습니다. (부팅까지 1~2분)"); }
            catch (Exception e) { toast(p.name + ": " + e.getMessage()); setBusy(p, null); }
        } });
    }
    int wake(Pc p) throws Exception {
        String mac = normMac(p.mac); if (mac == null) throw new Exception("MAC 형식 오류");
        String[] hx = mac.split("-"); byte[] mb = new byte[6]; for (int i = 0; i < 6; i++) mb[i] = (byte) Integer.parseInt(hx[i], 16);
        byte[] pk = new byte[6 + 16 * 6]; for (int i = 0; i < 6; i++) pk[i] = (byte) 0xFF; for (int i = 0; i < 16; i++) System.arraycopy(mb, 0, pk, 6 + i * 6, 6);
        List<String> tg = new ArrayList<>(); tg.add("255.255.255.255");
        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            DhcpInfo d = wm.getDhcpInfo();
            if (d != null && d.netmask != 0) { int bc = (d.ipAddress & d.netmask) | ~d.netmask; tg.add((bc & 0xff) + "." + ((bc >> 8) & 0xff) + "." + ((bc >> 16) & 0xff) + "." + ((bc >> 24) & 0xff)); }
        } catch (Exception e) { }
        if (p.ip.matches("\\d+\\.\\d+\\.\\d+\\.\\d+")) tg.add(p.ip.substring(0, p.ip.lastIndexOf('.')) + ".255");
        int sent = 0; DatagramSocket s = new DatagramSocket(); s.setBroadcast(true);
        try { for (String t : tg) for (int port : new int[]{9, 7}) { try { s.send(new DatagramPacket(pk, pk.length, InetAddress.getByName(t), port)); sent++; } catch (Exception e) { } } } finally { s.close(); }
        if (sent == 0) throw new Exception("신호를 보내지 못했습니다. Wi-Fi 연결을 확인하세요.");
        return sent;
    }

    void doOff(final Pc p) {
        if (sp.getString("srv", "").isEmpty()) { toast("끄기는 ⚙ → 서버 설정(Windows 의 z2roN_Power 주소)이 필요합니다."); return; }
        setBusy(p, "off");
        ex.execute(new Runnable() { public void run() {
            try { serverAct(p, "off"); } catch (Exception e) { toast(p.name + ": " + e.getMessage()); setBusy(p, null); }
        } });
    }
    String serverId(Pc p, JSONArray l) throws Exception {
        for (int i = 0; i < l.length(); i++) if (l.getJSONObject(i).optString("name").equalsIgnoreCase(p.name)) return l.getJSONObject(i).optString("id");
        throw new Exception("서버(Windows 프로그램)에 '" + p.name + "' 이름의 PC 가 등록되어 있지 않습니다.");
    }
    void serverAct(Pc p, String act) throws Exception {
        String id = serverId(p, new JSONArray(http("GET", "/api/pcs", null)));
        JSONObject r = new JSONObject(http("POST", "/api/act", "{\"ids\":[\"" + id + "\"],\"act\":\"" + act + "\"}"));
        JSONObject x = r.getJSONArray("results").getJSONObject(0);
        toast(p.name + ": " + x.optString("msg"));
        if (!x.optBoolean("ok")) setBusy(p, null);
    }

    // ---------------- 서버(Windows z2roN_Power) 통신 ----------------
    String base() { String s = sp.getString("srv", "").trim(); if (!s.startsWith("http")) s = "http://" + s; while (s.endsWith("/")) s = s.substring(0, s.length() - 1); return s; }
    String http(String method, String path, String body) throws Exception {
        for (int pass = 0; pass < 2; pass++) {
            if (cookie == null) login();
            HttpURLConnection c = (HttpURLConnection) new URL(base() + path).openConnection();
            c.setConnectTimeout(5000); c.setReadTimeout(30000); c.setRequestMethod(method);
            c.setRequestProperty("X-ZS", "1"); c.setRequestProperty("Cookie", cookie);
            if (body != null) { c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/json"); OutputStream o = c.getOutputStream(); o.write(body.getBytes("UTF-8")); o.close(); }
            int code = c.getResponseCode();
            String txt = read(code >= 400 ? c.getErrorStream() : c.getInputStream());
            if (code == 401 && pass == 0) { cookie = null; continue; }
            if (code >= 400) { String m = txt; try { m = new JSONObject(txt).optString("error", txt); } catch (Exception e) { } throw new Exception(m.isEmpty() ? "서버 오류 " + code : m); }
            return txt;
        }
        throw new Exception("서버에 로그인하지 못했습니다.");
    }
    void login() throws Exception {
        if (sp.getString("srv", "").trim().isEmpty()) throw new Exception("서버 주소가 설정되지 않았습니다.");
        HttpURLConnection c = (HttpURLConnection) new URL(base() + "/api/login").openConnection();
        c.setConnectTimeout(5000); c.setReadTimeout(15000); c.setRequestMethod("POST"); c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/json");
        JSONObject j = new JSONObject(); j.put("id", sp.getString("uid", "admin")); j.put("pw", sp.getString("upw", ""));
        OutputStream o = c.getOutputStream(); o.write(j.toString().getBytes("UTF-8")); o.close();
        int code = c.getResponseCode(); String txt = read(code >= 400 ? c.getErrorStream() : c.getInputStream());
        if (code >= 400) { String m = txt; try { m = new JSONObject(txt).optString("error", txt); } catch (Exception e) { } throw new Exception("서버 로그인 실패: " + m); }
        String sc = null; Map<String, List<String>> hd = c.getHeaderFields();
        for (Map.Entry<String, List<String>> en : hd.entrySet()) if (en.getKey() != null && en.getKey().equalsIgnoreCase("Set-Cookie")) for (String v : en.getValue()) if (v.startsWith("zs=")) sc = v.split(";")[0];
        if (sc == null) throw new Exception("서버 응답에 로그인 정보가 없습니다. (서버 프로그램이 v0.2.0 이상인지 확인)");
        cookie = sc;
    }
    static String read(InputStream in) throws Exception {
        if (in == null) return "";
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8")); StringBuilder b = new StringBuilder(); String l;
        while ((l = r.readLine()) != null) b.append(l).append('\n'); r.close(); return b.toString().trim();
    }

    // ---------------- 상태 확인 ----------------
    void refresh(final boolean manual) {
        if (manual) toast("상태 확인 중...");
        if (sp.getBoolean("rmt", false) && !sp.getString("srv", "").isEmpty()) {
            ex.execute(new Runnable() { public void run() {
                try {
                    JSONArray l = new JSONArray(http("GET", "/api/pcs", null));
                    final JSONObject st = new JSONObject(http("POST", "/api/status", "{}"));
                    final Map<String, Boolean> m = new HashMap<>();
                    for (Pc p : new ArrayList<>(pcs)) { try { String id = serverId(p, l); m.put(p.id, st.getJSONObject(id).optBoolean("up")); } catch (Exception e) { } }
                    h.post(new Runnable() { public void run() {
                        for (Map.Entry<String, Boolean> en : m.entrySet()) {
                            String k = en.getKey(); boolean r = en.getValue(); up.put(k, r);
                            String b = busy.get(k); Long t = busyT.get(k);
                            if (b != null) {
                                if (("on".equals(b) && r) || ("off".equals(b) && !r && t != null && System.currentTimeMillis() - t > 15000)) { busy.remove(k); busyT.remove(k); }
                                else if (t != null && System.currentTimeMillis() - t > 240000) { busy.remove(k); busyT.remove(k); }
                            }
                        }
                        ad.notifyDataSetChanged();
                    } });
                } catch (Exception e) { if (manual) toast("서버 연결 실패: " + e.getMessage()); }
            } });
            return;
        }
        for (final Pc p : new ArrayList<>(pcs)) {
            ex.execute(new Runnable() { public void run() {
                if (p.ip.isEmpty()) return;
                final boolean r = reach(p.ip);
                h.post(new Runnable() { public void run() {
                    up.put(p.id, r);
                    String b = busy.get(p.id); Long t = busyT.get(p.id);
                    if (b != null) {
                        if (("on".equals(b) && r) || ("off".equals(b) && !r && t != null && System.currentTimeMillis() - t > 15000)) { busy.remove(p.id); busyT.remove(p.id); }
                        else if (t != null && System.currentTimeMillis() - t > 240000) { busy.remove(p.id); busyT.remove(p.id); }
                    }
                    ad.notifyDataSetChanged();
                } });
            } });
        }
    }
    static boolean reach(String host) {
        try { if (InetAddress.getByName(host).isReachable(700)) return true; } catch (Exception e) { }
        for (int port : new int[]{445, 135, 139, 3389, 80}) {
            Socket s = new Socket();
            try { s.connect(new InetSocketAddress(host, port), 600); s.close(); return true; }
            catch (ConnectException e) { String m = String.valueOf(e.getMessage()); if (m.contains("refused") || m.contains("ECONNREFUSED")) return true; }
            catch (Exception e) { }
            finally { try { s.close(); } catch (Exception e) { } }
        }
        return false;
    }

    // ---------------- 대화상자 ----------------
    EditText et(String hint, String val) { EditText e = new EditText(this); e.setHint(hint); e.setText(val); e.setSingleLine(true); return e; }
    void editDialog(final Pc old) {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(dp(20), dp(8), dp(20), 0);
        final EditText n = et("컴퓨터 이름 (Windows PC 이름과 같게)", old == null ? "" : old.name);
        final EditText m = et("MAC 주소  AA-BB-CC-DD-EE-FF", old == null ? "" : old.mac);
        final EditText ip = et("IP 주소 (상태 표시에 필요) 예) 192.168.0.21", old == null ? "" : old.ip);
        final EditText g = et("그룹 (선택)", old == null ? "" : old.group);
        l.addView(n); l.addView(m); l.addView(ip); l.addView(g);
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(old == null ? "PC 등록" : "PC 수정").setView(l)
                .setPositiveButton("저장", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                    String name = n.getText().toString().trim(); if (name.isEmpty()) { toast("컴퓨터 이름을 입력하세요."); return; }
                    String mac = m.getText().toString().trim(); String nm = mac.isEmpty() ? "" : normMac(mac);
                    if (nm == null) { toast("MAC 주소 형식이 올바르지 않습니다."); return; }
                    Pc p = old; if (p == null) { p = new Pc(); p.id = Long.toString(System.currentTimeMillis(), 36); pcs.add(p); }
                    p.name = name; p.mac = nm; p.ip = ip.getText().toString().trim(); p.group = g.getText().toString().trim(); save(); refresh(false);
                } }).setNegativeButton("취소", null);
        if (old != null) b.setNeutralButton("삭제", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
            new AlertDialog.Builder(MainActivity.this).setMessage("'" + old.name + "' 를 목록에서 지울까요? (PC 자체에는 영향 없음)").setPositiveButton("지우기", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d2, int w2) { pcs.remove(old); save(); } }).setNegativeButton("취소", null).show();
        } });
        b.show();
    }

    void menu() {
        final String[] it = {"🖥 서버 설정 (끄기용 · Windows z2roN_Power)", "⬇ 서버에서 PC 목록 가져오기", "💾 백업 내보내기(공유)", "♻ 복원(붙여넣기)", "ℹ 정보 · 도움말"};
        new AlertDialog.Builder(this).setTitle("메뉴").setItems(it, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
            if (w == 0) serverDialog(); else if (w == 1) importServer(); else if (w == 2) backup(); else if (w == 3) restore(); else help();
        } }).show();
    }
    void serverDialog() {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(dp(20), dp(8), dp(20), 0);
        final CheckBox cb = new CheckBox(this); cb.setText("외부 접속 모드 (켜기·상태 확인도 서버 경유)"); cb.setChecked(sp.getBoolean("rmt", false));
        final EditText s = et("서버 주소:포트 예) 192.168.0.5:5906 또는 myhome.ddns.net:5906", sp.getString("srv", "")); final EditText u = et("아이디", sp.getString("uid", "admin")); final EditText p = et("암호", sp.getString("upw", ""));
        p.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        TextView t = new TextView(this); t.setText("Windows 의 z2roN_Power v0.2.0 이상에서 [설정 → 다른 기기(폰)에서도 접속 허용(LAN)] 을 켜고 다시 실행한 뒤, 그 PC 의 IP(또는 DDNS 주소)와 포트(Windows 설정의 접속 포트, 기본 5906)를 입력하세요.\n\n외부(모바일 데이터)에서 쓰려면 공유기에서 이 포트를 서버 PC 로 포트포워딩하고, 외부 접속 모드를 켜세요. 이 모드에서는 켜기 신호를 서버 PC 가 대신 보냅니다."); t.setTextSize(12);
        l.addView(s); l.addView(u); l.addView(p); l.addView(cb); l.addView(t);
        new AlertDialog.Builder(this).setTitle("서버 설정").setView(l).setPositiveButton("저장", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
            sp.edit().putString("srv", s.getText().toString().trim()).putString("uid", u.getText().toString().trim()).putString("upw", p.getText().toString()).putBoolean("rmt", cb.isChecked()).apply(); cookie = null; updateInfo(); toast("저장했습니다.");
        } }).setNegativeButton("취소", null).show();
    }
    void importServer() {
        if (sp.getString("srv", "").isEmpty()) { toast("먼저 서버 설정을 하세요."); return; }
        toast("가져오는 중...");
        ex.execute(new Runnable() { public void run() {
            try {
                JSONArray a = new JSONArray(http("GET", "/api/pcs", null)); int add = 0, upd = 0;
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i); String name = o.optString("name"); Pc f = null;
                    for (Pc p : pcs) if (p.name.equalsIgnoreCase(name)) f = p;
                    if (f == null) { f = new Pc(); f.id = Long.toString(System.currentTimeMillis(), 36) + i; f.name = name; pcs.add(f); add++; } else upd++;
                    f.mac = o.optString("mac"); if (!o.optString("ip").isEmpty()) f.ip = o.optString("ip"); f.group = o.optString("group");
                }
                final String m = "가져왔습니다: 추가 " + add + "대 · 갱신 " + upd + "대";
                runOnUiThread(new Runnable() { public void run() { save(); refresh(false); } }); toast(m);
            } catch (Exception e) { toast("실패: " + e.getMessage()); }
        } });
    }
    void backup() {
        String j = toJson();
        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("z2roN_Power", j));
        Intent i = new Intent(Intent.ACTION_SEND); i.setType("text/plain"); i.putExtra(Intent.EXTRA_TEXT, j); i.putExtra(Intent.EXTRA_SUBJECT, "z2roN_Power 백업");
        startActivity(Intent.createChooser(i, "백업 보내기 (클립보드에도 복사됨)"));
    }
    void restore() {
        final EditText e = new EditText(this); e.setHint("백업 내용을 붙여넣기"); e.setMinLines(5); e.setGravity(Gravity.TOP);
        try { ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE); if (cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) { CharSequence c = cm.getPrimaryClip().getItemAt(0).getText(); if (c != null && c.toString().trim().startsWith("[")) e.setText(c); } } catch (Exception x) { }
        new AlertDialog.Builder(this).setTitle("복원 (현재 목록에 합칩니다)").setView(e).setPositiveButton("복원", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
            try {
                JSONArray a = new JSONArray(e.getText().toString().trim()); int add = 0;
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i); Pc f = null; for (Pc p : pcs) if (p.name.equalsIgnoreCase(o.optString("name"))) f = p;
                    if (f == null) { f = new Pc(); f.id = Long.toString(System.currentTimeMillis(), 36) + i; pcs.add(f); add++; }
                    f.name = o.optString("name"); f.mac = o.optString("mac"); f.ip = o.optString("ip"); f.group = o.optString("group");
                }
                save(); refresh(false); toast("복원했습니다: 추가 " + add + "대 (같은 이름은 갱신)");
            } catch (Exception x) { toast("백업 형식이 올바르지 않습니다."); }
        } }).setNegativeButton("취소", null).show();
    }
    void help() {
        new AlertDialog.Builder(this).setTitle("z2roN Power v0.1.1").setMessage(
                "• 켜기: (기본) 이 폰이 같은 Wi-Fi(공유기) 안의 PC 로 Wake-on-LAN 신호를 보냅니다. (PC 는 유선 랜 + BIOS 의 Wake on LAN 사용 + 대상PC설정.bat 실행)\n\n" +
                "• 끄기: Windows 의 z2roN_Power 프로그램(서버)에 요청합니다. ⚙ → 서버 설정 필요.\n\n" +
                "• 상태: 등록한 IP 로 연결을 확인합니다. IP 를 고정(공유기에서 고정 할당)해 두면 좋습니다.\n\n" +
                "• 같은 공유기(Wi-Fi)에 연결돼 있어야 합니다. 외부(모바일 데이터)에서는 ⚙ 서버 설정에서 외부 접속 모드를 켜고 DDNS 주소:포트로 서버에 접속하세요.").setPositiveButton("확인", null).show();
    }
}
