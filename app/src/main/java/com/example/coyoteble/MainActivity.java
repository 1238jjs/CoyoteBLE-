package com.example.coyoteble;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {
    private static final UUID SERVICE = UUID.fromString("0000180c-0000-1000-8000-00805f9b34fb");
    private static final UUID WRITE = UUID.fromString("0000150a-0000-1000-8000-00805f9b34fb");
    private static final UUID NOTIFY = UUID.fromString("0000150b-0000-1000-8000-00805f9b34fb");
    private static final UUID BATTERY_SERVICE = UUID.fromString("0000180a-0000-1000-8000-00805f9b34fb");
    private static final UUID BATTERY = UUID.fromString("00001500-0000-1000-8000-00805f9b34fb");
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");

    private BluetoothManager manager;
    private BluetoothAdapter adapter;
    private BluetoothGattServer server;
    private BluetoothLeAdvertiser advertiser;
    private TextView status, log;
    private Button start, stop, check, notifyButton;
    private BluetoothGattCharacteristic notifyChar;
    private BluetoothGattCharacteristic batteryChar;
    private BluetoothDevice connectedDevice;
    private int servicesAdded = 0;
    private BluetoothLeAdvertiser activeAdvertiser;
    private boolean advertising = false;
    private final StringBuilder logs = new StringBuilder();

    private void addLog(String s) {
        logs.insert(0, s + "\n");
        if (logs.length() > 5000) logs.setLength(5000);
        runOnUiThread(() -> log.setText(logs.toString()));
    }
    private boolean has(String p) { return Build.VERSION.SDK_INT < 23 || checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }
    private boolean permissions() {
        if (Build.VERSION.SDK_INT >= 31) {
            return has(Manifest.permission.BLUETOOTH_SCAN) &&
                   has(Manifest.permission.BLUETOOTH_CONNECT) &&
                   has(Manifest.permission.BLUETOOTH_ADVERTISE);
        }
        return true;
    }
    private void requestPerms() {
        if (Build.VERSION.SDK_INT >= 31 && !permissions()) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE}, 10);
        } else checkCapabilities();
    }

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        manager = (BluetoothManager)getSystemService(BLUETOOTH_SERVICE);
        adapter = manager.getAdapter();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(1); root.setPadding(28, 24, 28, 20);
        TextView title = new TextView(this); title.setText("Coyote BLE Lab"); title.setTextSize(25); title.setPadding(0,0,0,14);
        status = new TextView(this); status.setTextSize(15); status.setText("等待检测…"); status.setPadding(0,0,0,14);
        check = new Button(this); check.setText("检测 BLE 能力");
        start = new Button(this); start.setText("启动虚拟郊狼广播"); start.setEnabled(false);
        stop = new Button(this); stop.setText("停止模拟"); stop.setEnabled(false);
        notifyButton = new Button(this); notifyButton.setText("发送模拟状态通知"); notifyButton.setEnabled(false);
        TextView logTitle = new TextView(this); logTitle.setText("通信日志"); logTitle.setTextSize(18); logTitle.setPadding(0,12,0,6);
        log = new TextView(this); log.setTextSize(12); log.setTextIsSelectable(true);
        ScrollView scroll = new ScrollView(this); scroll.addView(log);
        root.addView(title); root.addView(status); root.addView(check); root.addView(start);
        root.addView(stop); root.addView(notifyButton); root.addView(logTitle);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        check.setOnClickListener(v -> requestPerms());
        start.setOnClickListener(v -> startEmulator());
        stop.setOnClickListener(v -> stopEmulator());
        notifyButton.setOnClickListener(v -> sendTestNotification());
        requestPerms();
    }

    @Override public void onRequestPermissionsResult(int req, String[] p, int[] g) {
        super.onRequestPermissionsResult(req,p,g);
        if (req == 10) {
            if (permissions()) checkCapabilities();
            else status.setText("缺少蓝牙权限，请在系统设置中允许附近设备权限。");
        }
    }

    private void checkCapabilities() {
        if (adapter == null) { status.setText("设备没有 BluetoothAdapter"); return; }
        boolean enabled = adapter.isEnabled();
        boolean multi = adapter.isMultipleAdvertisementSupported();
        BluetoothLeAdvertiser a = adapter.getBluetoothLeAdvertiser();
        boolean adv = a != null;
        boolean gatt = false;
        try {
            BluetoothGattServer s = manager.openGattServer(this, new BluetoothGattServerCallback(){});
            gatt = s != null;
            if (s != null) s.close();
        } catch (Exception e) { addLog("GATT 检测异常：" + e); }
        status.setText("蓝牙开启：" + enabled +
            "\nBLE Adapter：支持" +
            "\nMultiple Advertisement：" + multi +
            "\nAdvertiser 对象：" + adv +
            "\nGATT Server 创建：" + gatt +
            "\n\n提示：最终以实际启动广播和手表连接结果为准。");
        start.setEnabled(enabled && adv && gatt);
        addLog("检测完成：enabled=" + enabled + ", multiAdv=" + multi + ", advertiser=" + adv + ", gatt=" + gatt);
    }

    private void startEmulator() {
        if (!permissions()) { requestPerms(); return; }
        if (adapter == null || !adapter.isEnabled()) { addLog("请先打开手机蓝牙"); return; }
        advertiser = adapter.getBluetoothLeAdvertiser();
        if (advertiser == null) { addLog("系统未提供 BLE Advertiser"); return; }
        try {
            server = manager.openGattServer(this, new BluetoothGattServerCallback() {
                @Override public void onConnectionStateChange(BluetoothDevice device, int statusCode, int newState) {
                    if (newState == BluetoothProfile.STATE_CONNECTED) connectedDevice = device;
                    else if (connectedDevice != null && connectedDevice.equals(device)) connectedDevice = null;
                    addLog("GATT 连接状态：" + (newState == BluetoothProfile.STATE_CONNECTED ? "已连接" : "已断开") + "，status=" + statusCode);
                }
                @Override public void onServiceAdded(int statusCode, BluetoothGattService service) {
                    if (statusCode == BluetoothGatt.GATT_SUCCESS) {
                        servicesAdded++;
                        addLog("GATT 服务注册成功：" + service.getUuid());
                        if (servicesAdded == 1) {
                            BluetoothGattService batterySvc = new BluetoothGattService(BATTERY_SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY);
                            batteryChar = new BluetoothGattCharacteristic(BATTERY,
                                BluetoothGattCharacteristic.PROPERTY_READ | BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                                BluetoothGattCharacteristic.PERMISSION_READ);
                            batteryChar.setValue(new byte[]{75});
                            batteryChar.addDescriptor(new BluetoothGattDescriptor(CCCD,
                                BluetoothGattDescriptor.PERMISSION_READ | BluetoothGattDescriptor.PERMISSION_WRITE));
                            batterySvc.addCharacteristic(batteryChar);
                            server.addService(batterySvc);
                        } else if (servicesAdded == 2) {
                            beginAdvertising();
                        }
                    } else {
                        addLog("GATT 服务注册失败，status=" + statusCode);
                    }
                }
                @Override public void onCharacteristicReadRequest(BluetoothDevice device, int requestId, int offset,
                    BluetoothGattCharacteristic characteristic) {
                    if (server != null) {
                        byte[] value = characteristic.getUuid().equals(BATTERY) ? new byte[]{75} : new byte[]{0};
                        server.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value);
                    }
                }
                @Override public void onCharacteristicWriteRequest(BluetoothDevice device, int requestId,
                    BluetoothGattCharacteristic characteristic, boolean preparedWrite, boolean responseNeeded,
                    int offset, byte[] value) {
                    addLog("收到写入：" + characteristic.getUuid() + "，数据=" + hex(value));
                    if (responseNeeded && server != null) server.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value);
                }
                @Override public void onDescriptorWriteRequest(BluetoothDevice device, int requestId,
                    BluetoothGattDescriptor descriptor, boolean preparedWrite, boolean responseNeeded,
                    int offset, byte[] value) {
                    if (responseNeeded && server != null) server.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value);
                    addLog("Notify 订阅配置已写入");
                }
            });
            if (server == null) { addLog("无法创建 GATT Server"); return; }

            BluetoothGattService svc = new BluetoothGattService(SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY);
            BluetoothGattCharacteristic write = new BluetoothGattCharacteristic(WRITE,
                BluetoothGattCharacteristic.PROPERTY_WRITE | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
                BluetoothGattCharacteristic.PERMISSION_WRITE);
            notifyChar = new BluetoothGattCharacteristic(NOTIFY,
                BluetoothGattCharacteristic.PROPERTY_NOTIFY, BluetoothGattCharacteristic.PERMISSION_READ);
            notifyChar.addDescriptor(new BluetoothGattDescriptor(CCCD,
                BluetoothGattDescriptor.PERMISSION_READ | BluetoothGattDescriptor.PERMISSION_WRITE));
            svc.addCharacteristic(write); svc.addCharacteristic(notifyChar);
            server.addService(svc);

            servicesAdded = 0;
            // 电量服务在第一个服务注册成功后，由 onServiceAdded 回调顺序添加。
            // 两个服务均注册成功后才启动广播。
            activeAdvertiser = advertiser;
        } catch (SecurityException e) { addLog("权限不足：" + e.getMessage()); }
          catch (Exception e) { addLog("启动失败：" + e); }
    }

    private void beginAdvertising() {
        if (advertiser == null || !permissions()) return;
        AdvertiseSettings settings = new AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
            .setConnectable(true).setTimeout(0).build();
        AdvertiseData data = new AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addServiceUuid(new android.os.ParcelUuid(SERVICE)).build();
        advertiser.startAdvertising(settings, data, new AdvertiseCallback() {
            @Override public void onStartSuccess(AdvertiseSettings s) {
                advertising = true;
                runOnUiThread(() -> {
                    status.setText("虚拟 BLE 外设广播中\\n服务 UUID：180C\\n请手表按服务 UUID 扫描；广播不伪装真实郊狼身份。");
                    stop.setEnabled(true); notifyButton.setEnabled(true); start.setEnabled(false);
                });
                addLog("BLE 广播启动成功。");
            }
            @Override public void onStartFailure(int error) {
                addLog("广播启动失败，错误码=" + error);
                runOnUiThread(() -> status.setText("广播启动失败，错误码：" + error));
            }
        });
    }

    private void sendTestNotification() {
        if (server == null || notifyChar == null || connectedDevice == null) {
            addLog("尚无已连接的手表，无法发送通知");
            return;
        }
        try {
            notifyChar.setValue(("TEST:" + System.currentTimeMillis()).getBytes(StandardCharsets.UTF_8));
            server.notifyCharacteristicChanged(connectedDevice, notifyChar, false);
            addLog("已发送模拟状态通知");
        } catch (Exception e) { addLog("通知失败：" + e); }
    }
    private String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format("%02X ", x));
        return s.toString().trim();
    }
    private void stopEmulator() {
        try { if (advertiser != null && advertising) advertiser.stopAdvertising(new AdvertiseCallback(){}); } catch (Exception ignored) {}
        try { if (server != null) { server.close(); server = null; } } catch (Exception ignored) {}
        advertising = false;
        connectedDevice = null;
        start.setEnabled(true); stop.setEnabled(false); notifyButton.setEnabled(false);
        status.setText("模拟已停止");
        addLog("模拟器已停止");
    }
    @Override protected void onDestroy() { stopEmulator(); super.onDestroy(); }
}
