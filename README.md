# Coyote BLE Lab (测试模拟器)

这是一个 Android BLE 外设/GATT Server 测试应用，供一加 Ace 5 模拟 BLE 服务、让 Wear OS 手表测试扫描和 GATT 连接使用。

## 重要限制
- 这是 BLE 接口模拟器，不是完整郊狼 3.0 固件模拟器。
- 广播包不会伪造真实设备身份，也不会伪造厂商数据。
- 只提供服务 UUID `180C`、测试 Write/Notify 特征及虚拟电量特征。
- 不实现真实刺激控制协议，不产生刺激输出。
- 手机广播名称沿用系统蓝牙名称；应用不会强制修改系统蓝牙名称。
- 手表端需按 Service UUID 扫描，不能只依赖名称 `47L121000`。

## 在线编译（无需 Android Studio）
1. 在 GitHub 新建一个空仓库，例如 `CoyoteBLE`。
2. 上传本项目全部文件（包括隐藏目录 `.github`）。
3. 打开仓库的 Actions 页面。
4. 选择 `Build Android APK`，点击 `Run workflow`。
5. 构建完成后进入该次运行页面底部的 Artifacts，下载 `CoyoteBLE-debug`。
6. 解压后安装 `app-debug.apk`。

## 本地编译
需要 JDK 17、Gradle 8.9、Android SDK Platform 35 和 Build Tools 35.0.0。
运行 `gradle assembleDebug`，APK 输出在 `app/build/outputs/apk/debug/app-debug.apk`。

## 使用
1. 在一加手机上安装并打开应用。
2. 授予“附近设备”权限并打开蓝牙。
3. 点“检测 BLE 能力”。
4. 点“启动虚拟郊狼广播”。
5. 手表端扫描 Service UUID `0000180c-0000-1000-8000-00805f9b34fb` 并连接。
6. 测试结束点“停止模拟”。

若手表扫描不到，先检查手机系统是否允许应用使用附近设备权限，以及是否有其他设备占用/限制 BLE 广播。
