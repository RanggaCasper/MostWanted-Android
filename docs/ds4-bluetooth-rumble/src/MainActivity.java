package com.ds4vibe;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.widget.TextView;

import java.lang.reflect.Method;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.zip.CRC32;

public class MainActivity extends Activity {
    private static final String TAG = "DS4Vibe";
    static { System.loadLibrary("ds4send"); }
    private static native boolean nativeSendData(Object proxy, BluetoothDevice device, String report);
    private static final String TARGET_MAC = "85:54:32:34:42:AA";

    private TextView status;
    private static final CountDownLatch proxyLatch = new CountDownLatch(1);
    private static volatile Object hidProxy;

    private void ui(final String msg) {
        Log.i(TAG, msg);
        runOnUiThread(new Runnable() {
            @Override public void run() {
                if (status != null) status.setText(status.getText() + "\n" + msg);
            }
        });
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        status = new TextView(this);
        status.setGravity(Gravity.START);
        status.setTextSize(12f);
        status.setPadding(24, 24, 24, 24);
        setContentView(status);
        ui("DS4Vibe iniciado");

        if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            ui("Solicitando permiso BLUETOOTH_CONNECT...");
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 1);
            return;
        }
        startVibe();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (requestCode == 1) {
            boolean ok = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            ui("Permiso BLUETOOTH_CONNECT concedido=" + ok);
            if (ok) startVibe();
        }
    }

    private void startVibe() {
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
                    BluetoothAdapter adapter = bm.getAdapter();
                    if (adapter == null) { ui("BluetoothAdapter null"); return; }
                    ui("Adaptador listo, estado=" + adapter.getState());

                    String mac = TARGET_MAC;
                    Set<BluetoothDevice> bonded = adapter.getBondedDevices();
                    if (bonded != null) {
                        for (BluetoothDevice bd : bonded) {
                            ui("Vinculado: " + bd.getAddress() + " nombre=" + bd.getName());
                            if (TARGET_MAC.equalsIgnoreCase(bd.getAddress())) mac = bd.getAddress();
                        }
                    }
                    final BluetoothDevice dev = adapter.getRemoteDevice(mac);
                    ui("Usando dispositivo " + dev.getAddress());

                    adapter.getProfileProxy(getApplicationContext(), new BluetoothProfile.ServiceListener() {
                        @Override public void onServiceConnected(int profile, BluetoothProfile proxy) {
                            Log.i(TAG, "onServiceConnected profile=" + profile + " proxy=" + proxy);
                            hidProxy = proxy;
                            proxyLatch.countDown();
                        }
                        @Override public void onServiceDisconnected(int profile) {
                            Log.i(TAG, "onServiceDisconnected profile=" + profile);
                            hidProxy = null;
                        }
                    }, 4 /* HID_HOST */);

                    if (!proxyLatch.await(8, TimeUnit.SECONDS)) {
                        ui("Timeout esperando proxy HID_HOST");
                        return;
                    }
                    Object proxy = hidProxy;
                    ui("Proxy HID_HOST obtenido: " + proxy);

                    Method sendData = null;
                    try {
                        sendData = proxy.getClass().getMethod("sendData", BluetoothDevice.class, String.class);
                        sendData.setAccessible(true);
                        ui("Metodo sendData encontrado (reflexion)");
                    } catch (Throwable t) {
                        ui("Reflexion no disponible: " + t + "; se usara JNI");
                    }

                    byte[] base = buildReport(0x07, 0x04, 0, 0, 255);
                    int[][] phases = {
                            {255, 255, 1000},
                            {0, 0, 250},
                            {255, 0, 500},
                            {0, 0, 250},
                            {0, 255, 500},
                            {0, 0, 250},
                            {255, 255, 800},
                            {0, 0, 400},
                    };
                    int ok = 0, fail = 0;
                    for (int[] ph : phases) {
                        byte[] rep = withMotors(base, ph[0], ph[1]);
                        String hex = hex(rep);
                        int elapsed = 0;
                        boolean last = false;
                        while (elapsed < ph[2]) {
                            try {
                                if (sendData != null) {
                                    Object res = sendData.invoke(proxy, dev, hex);
                                    last = Boolean.TRUE.equals(res);
                                } else {
                                    last = nativeSendData(proxy, dev, hex);
                                }
                            } catch (Throwable t) {
                                ui("sendData lanzo: " + t + (t.getCause() != null ? " causa=" + t.getCause() : ""));
                                last = false;
                            }
                            if (last) ok++; else fail++;
                            Thread.sleep(60);
                            elapsed += 60;
                        }
                        ui("Fase " + ph[0] + "/" + ph[1] + " -> " + last);
                    }
                    ui("Enviados ok=" + ok + " fallos=" + fail);
                } catch (Throwable t) {
                    ui("ERROR: " + t);
                    Log.e(TAG, "FATAL", t);
                }
            }
        }, "vibe").start();
    }

    static byte[] buildReport(int flag0, int flag1, int r, int g, int b) {
        byte[] report = new byte[78];
        report[0] = 0x11;
        report[1] = (byte) 0xC0;
        report[3] = (byte) flag0;
        report[4] = (byte) flag1;
        report[8] = (byte) r;
        report[9] = (byte) g;
        report[10] = (byte) b;
        return report;
    }

    static byte[] withMotors(byte[] base, int fast, int slow) {
        byte[] rep = base.clone();
        rep[6] = (byte) fast;
        rep[7] = (byte) slow;
        byte[] crcBuf = new byte[75];
        crcBuf[0] = (byte) 0xA2;
        System.arraycopy(rep, 0, crcBuf, 1, 74);
        CRC32 crc = new CRC32();
        crc.update(crcBuf, 0, 75);
        long v = crc.getValue();
        rep[74] = (byte) (v & 0xFF);
        rep[75] = (byte) ((v >> 8) & 0xFF);
        rep[76] = (byte) ((v >> 16) & 0xFF);
        rep[77] = (byte) ((v >> 24) & 0xFF);
        return rep;
    }

    static String hex(byte[] d) {
        StringBuilder sb = new StringBuilder(d.length * 2);
        for (byte x : d) sb.append(String.format("%02X", x & 0xFF));
        return sb.toString();
    }
}
