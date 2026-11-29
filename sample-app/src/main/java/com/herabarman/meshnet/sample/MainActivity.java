package com.herabarman.meshnet.sample;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.herabarman.meshnet.android.MeshNet;
import com.herabarman.meshnet.kit.MeshClient;

/**
 * Smallest useful MeshNet app: pick your id, chat with an id, send SOS, share / add contact cards, see diagnostics.
 * All UI is built in code (no XML), so it can be built from a phone IDE. NOT compiled or run in the build environment.
 */
public class MainActivity extends Activity {
    private MeshNet mesh;
    private TextView log, status;
    private EditText peer, input, card;
    private SharedPreferences prefs;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("sample", MODE_PRIVATE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 24, 24, 24);
        status = new TextView(this); status.setText("not started");
        peer = field("friend's id", root, status);
        log = new TextView(this);
        ScrollView sv = new ScrollView(this); sv.addView(log);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        input = new EditText(this); input.setHint("message"); root.addView(input);
        LinearLayout row = new LinearLayout(this); root.addView(row);
        row.addView(btn("Send", new View.OnClickListener() { public void onClick(View v) { send(false); } }));
        row.addView(btn("SOS", new View.OnClickListener() { public void onClick(View v) { send(true); } }));
        row.addView(btn("Info", new View.OnClickListener() { public void onClick(View v) {
            if (mesh != null) say("--- " + mesh.client().diagnostics()); } }));
        card = new EditText(this); card.setHint("paste a friend's contact card (mesh1:...)"); root.addView(card);
        LinearLayout row2 = new LinearLayout(this); root.addView(row2);
        row2.addView(btn("Share my card", new View.OnClickListener() { public void onClick(View v) { shareCard(); } }));
        row2.addView(btn("Add card", new View.OnClickListener() { public void onClick(View v) { addCard(); } }));
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 23) requestPermissions(MeshNet.requiredPermissions(), 1);
    }

    private EditText field(String hint, LinearLayout root, TextView st) {
        final EditText me = new EditText(this);
        me.setHint("my id (letters/digits)"); me.setText(prefs.getString("me", ""));
        root.addView(st); root.addView(me);
        Button go = btn("Start", new View.OnClickListener() { public void onClick(View v) { start(me.getText().toString().trim()); } });
        root.addView(go);
        EditText p = new EditText(this); p.setHint(hint); p.setInputType(InputType.TYPE_CLASS_TEXT); root.addView(p);
        return p;
    }

    private Button btn(String t, View.OnClickListener l) { Button x = new Button(this); x.setText(t); x.setOnClickListener(l); return x; }

    @Override public void onRequestPermissionsResult(int c, String[] p, int[] r) { /* the user can press Start after granting */ }

    private void start(String me) {
        if (me.length() == 0) { toast("enter your id"); return; }
        if (mesh != null) { toast("already running"); return; }
        prefs.edit().putString("me", me).apply();
        mesh = MeshNet.start(this, me, new MeshClient.Listener() {
            @Override public void onText(String from, long id, long ts, String text) { say(from + ": " + text); }
            @Override public void onBytes(String from, long id, byte[] d) { say(from + " sent " + d.length + " bytes"); }
            @Override public void onDelivered(long id) { say("✓ delivered #" + id); }
            @Override public void onFailed(long id, String why) { say("✗ failed #" + id + ": " + why); }
            @Override public void onSeen(long id) { say("✓✓ seen #" + id); }
            @Override public void onPeers(int n) { status.setText("running as " + prefs.getString("me", "?") + " | neighbours: " + n); }
        }, null, null);
        status.setText("running as " + me);
    }

    private void send(boolean sos) {
        if (mesh == null) { toast("press Start first"); return; }
        String to = peer.getText().toString().trim(), t = input.getText().toString();
        if (to.length() == 0 || t.length() == 0) { toast("friend id and message needed"); return; }
        long id = sos ? mesh.sendSos(to, t) : mesh.sendText(to, t);
        say("me → " + to + ": " + t + "  (#" + id + ")");
        input.setText("");
    }

    private void shareCard() {
        if (mesh == null) { toast("press Start first"); return; }
        String c = mesh.client().myContactCard();
        ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("card", c));
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, c);
        startActivity(Intent.createChooser(i, "Share my contact card"));
    }

    private void addCard() {
        if (mesh == null) { toast("press Start first"); return; }
        MeshClient.ContactResult r = mesh.client().addContact(card.getText().toString().trim());
        toast(String.valueOf(r));
        if (r == MeshClient.ContactResult.KEY_CONFLICT) say("WARNING: this id already has a different key. Do not trust it.");
    }

    private void say(String s) { log.append(s + "\n"); }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    @Override protected void onDestroy() { super.onDestroy(); /* keep running via MeshService in a real app */ }
}
