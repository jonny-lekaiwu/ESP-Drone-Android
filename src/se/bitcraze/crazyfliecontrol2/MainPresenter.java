package se.bitcraze.crazyfliecontrol2;

import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.util.Map;

import se.bitcraze.crazyflie.lib.crazyflie.ConnectionAdapter;
import se.bitcraze.crazyflie.lib.crazyflie.Crazyflie;
import se.bitcraze.crazyflie.lib.crazyradio.ConnectionData;
import se.bitcraze.crazyflie.lib.crazyradio.RadioDriver;
import se.bitcraze.crazyflie.lib.crtp.CommanderPacket;
import se.bitcraze.crazyflie.lib.crtp.CrtpDriver;
import se.bitcraze.crazyflie.lib.crtp.CrtpPacket;
import se.bitcraze.crazyflie.lib.crtp.ZDistancePacket;
import se.bitcraze.crazyflie.lib.log.LogAdapter;
import se.bitcraze.crazyflie.lib.log.LogConfig;
import se.bitcraze.crazyflie.lib.log.Logg;
import se.bitcraze.crazyflie.lib.param.Param;
import se.bitcraze.crazyflie.lib.param.ParamListener;
import se.bitcraze.crazyflie.lib.toc.Toc;
import se.bitcraze.crazyflie.lib.toc.VariableType;
import se.bitcraze.crazyfliecontrol.ble.BleLink;
import se.bitcraze.crazyfliecontrol.console.ConsoleListener;
import se.bitcraze.crazyfliecontrol.controller.AbstractController;
import se.bitcraze.crazyfliecontrol.controller.GamepadController;
import se.bitcraze.crazyfliecontrol.controller.IController;

public class MainPresenter {

    private static final String LOG_TAG = "Crazyflie-MainPresenter";
    private MainActivity mainActivity;

    private Crazyflie mCrazyflie;
    private CrtpDriver mDriver;

    private Logg mLogg;
    private LogConfig mDefaultLogConfig = null;

    private Toc mLogToc;
    private Toc mParamToc;

    private boolean mHeadlightToggle = false;
    private boolean mSoundToggle = false;
    private int mRingEffect = 0;
    private int mNoRingEffect = 0;
    private int mCpuFlash = 0;
    private boolean isZrangerAvailable = false;
    private boolean heightHold = false;
    private volatile int mCurrentFlightMode = PosHoldTelemetry.FLIGHT_MODE_STABILIZE;

    private Thread mSendJoystickDataThread;
    private ConsoleListener mConsoleListener;

    public MainPresenter(MainActivity mainActivity) {
        this.mainActivity = mainActivity;
    }

    public void onDestroy() {
        this.mainActivity = null;
    }

    public boolean isConnected() {
        return mCrazyflie != null && mCrazyflie.isConnected();
    }

    public boolean isUdpSession() {
        return mDriver instanceof EspUdpDriver;
    }

    public void syncUdpVideoConfig(boolean widescreen, boolean adaptiveQs) {
        CrtpDriver drv = mDriver;
        if (drv instanceof EspUdpDriver) {
            ((EspUdpDriver) drv).sendVideoConfigNow(widescreen, adaptiveQs);
        }
    }

    private ConnectionAdapter crazyflieConnectionAdapter = new ConnectionAdapter() {

        @Override
        public void connectionRequested() {
            if (mainActivity != null) mainActivity.showToastie("正在连接…");
        }

        @Override
        public void connected() {
            if (mainActivity == null) return;
            if (mCrazyflie == null) {
                mainActivity.setConnectionButtonConnected();
                return;
            }
            CrtpDriver driver = mCrazyflie.getDriver();
            if (driver instanceof BleLink) {
                mainActivity.setConnectionButtonConnectedBle();
                mCrazyflie.startConnectionSetup_BLE();
            } else if (driver instanceof EspUdpDriver) {
                mainActivity.setConnectionButtonConnected();
                mainActivity.ensureVideoReceiver();
                mainActivity.setVideoConnectionExpected(true);
                mainActivity.onUdpLinkConnected(true);
                mCrazyflie.startConnectionSetup_BLE();
            } else {
                mainActivity.setConnectionButtonConnected();
            }
        }

        @Override
        public void setupFinished() {
            if (mainActivity == null || mCrazyflie == null) return;
            mainActivity.ensureVideoReceiver();
            mainActivity.setVideoConnectionExpected(true);
            Param param = mCrazyflie.getParam();
            if (param != null) {
                final Toc paramToc = param.getToc();
                if (paramToc != null) {
                    mParamToc = paramToc;
                    checkForBuzzerDeck();
                    checkForNoOfRingEffects();
                    checkForZRanger();
                }
            }
            mLogg = mCrazyflie.getLogg();
            if (mLogg != null) {
                final Toc logToc = mLogg.getToc();
                if (logToc != null) {
                    mLogToc = logToc;
                    mDefaultLogConfig = createDefaultLogConfig();
                    startLogConfigs(mDefaultLogConfig);
                }
            }
            startSendJoystickDataThread();
            mainActivity.onControlLinkReady();
        }

        @Override
        public void connectionLost(final String msg) {
            TinyDroneLog.write("LINK_ERR", "Connection lost: " + msg);
            if (mainActivity != null) {
                mainActivity.showToastie(msg);
                mainActivity.setConnectionButtonDisconnected();
            }
            disconnect();
        }

        @Override
        public void connectionFailed(final String msg) {
            TinyDroneLog.write("LINK_ERR", "Connection failed: " + msg);
            if (mainActivity != null) {
                mainActivity.showToastie(msg);
            }
            disconnect();
        }

        @Override
        public void disconnected() {
            TinyDroneLog.write("LINK", "Driver disconnected");
            if (mainActivity != null) {
                mainActivity.setConnectionButtonDisconnected();
                mainActivity.disableButtonsAndResetBatteryLevel();
                mainActivity.setVideoConnectionExpected(false);
                mainActivity.onUdpLinkConnected(false);
            }
            stopLogConfigs(mDefaultLogConfig);
        }

        @Override
        public void linkQualityUpdated(final int quality) {
            if (mainActivity != null) {
                mainActivity.setLinkQualityText(quality + "%");
            }
        }
    };

    private void checkForBuzzerDeck() {
        mCrazyflie.getParam().addParamListener(new ParamListener("cpu", "flash") {
            @Override
            public void updated(String name, Number value) {
                mCpuFlash = mCrazyflie.getParam().getValue("cpu.flash").intValue();
                if (mCpuFlash == 1024 && mainActivity != null) {
                    mainActivity.setBuzzerSoundButtonEnablement(true);
                }
                Log.d(LOG_TAG, "CPU flash: " + mCpuFlash);
            }
        });
        mCrazyflie.getParam().requestParamUpdate("cpu.flash");
    }

    private void checkForZRanger() {
        mCrazyflie.getParam().addParamListener(new ParamListener("deck", "bcZRanger") {
            @Override
            public void updated(String name, Number value) {
                isZrangerAvailable = mCrazyflie.getParam().getValue("deck.bcZRanger").intValue() == 1;
                Log.d(LOG_TAG, "is zRanger installed: " + isZrangerAvailable);
            }
        });
        mCrazyflie.getParam().requestParamUpdate("deck.bcZRanger");
    }

    private void checkForNoOfRingEffects() {
        mCrazyflie.getParam().addParamListener(new ParamListener("ring", "neffect") {
            @Override
            public void updated(String name, Number value) {
                mNoRingEffect = mCrazyflie.getParam().getValue("ring.neffect").intValue();
                if (mNoRingEffect > 0 && mainActivity != null) {
                    mainActivity.setRingEffectButtonEnablement(true);
                    mainActivity.setHeadlightButtonEnablement(true);
                }
                Log.d(LOG_TAG, "No of ring effects: " + mNoRingEffect);
            }
        });
        mCrazyflie.getParam().requestParamUpdate("ring.neffect");
    }

    private void sendPacket(CrtpPacket packet) {
        if (mCrazyflie != null) {
            mCrazyflie.sendPacket(packet);
        }
    }

    public void sendNeutralAssistedSetpointNow() {
        if (mCrazyflie == null || mainActivity == null) return;
        boolean assisted = PosHoldTelemetry.isAssistedMode(mCurrentFlightMode);
        // Tiny-Drone firmware mixer is natively QUAD_FORMATION_X; never apply 45-deg clientXmode!
        boolean xmode = !isUdpSession()
                && mainActivity.getControls() != null
                && mainActivity.getControls().isXmode();
        boolean carefree = (mCurrentFlightMode != PosHoldTelemetry.FLIGHT_MODE_POSHOLD)
                && mainActivity.isCarefreeMode();
        char neutralThrust = (char) (assisted ? PosHoldTelemetry.ALT_HOLD_CENTER : 0);
        sendPacket(new CommanderPacket(
                0.0f, 0.0f, 0.0f, neutralThrust, xmode, carefree));
    }

    /**
     * Start thread to periodically send commands containing the user input
     * (30 Hz on Tiny-Drone Wi-Fi UDP to match Web UI / avoid Core-0 contention; 50 Hz on Radio/BLE).
     */
    private void startSendJoystickDataThread() {
        if (mSendJoystickDataThread != null) {
            mSendJoystickDataThread.interrupt();
            mSendJoystickDataThread = null;
        }
        mSendJoystickDataThread = new Thread(new Runnable() {
            @Override
            public void run() {
                while (mainActivity != null && mCrazyflie != null) {
                    IController controller = mainActivity.getController();
                    if (controller == null) {
                        Log.d(LOG_TAG, "SendJoystickDataThread: controller is null.");
                        break;
                    }
                    boolean udpTinyDrone = isUdpSession();
                    int mode = mCurrentFlightMode;
                    boolean assisted = PosHoldTelemetry.isAssistedMode(mode);
                    // Never rotate Tiny-Drone sticks by 45 degrees (100% aligned with web_remote.html)
                    boolean xmode = !udpTinyDrone && mainActivity.getControls().isXmode();
                    if (udpTinyDrone && !mainActivity.isFlightModeSyncedFromDrone()) {
                        int safeThr = assisted ? PosHoldTelemetry.ALT_HOLD_CENTER : 0;
                        sendPacket(new CommanderPacket(0.0f, 0.0f, 0.0f, (char) safeThr,
                                false, false));
                    } else {
                        float roll = controller.getRoll();
                        float pitch = controller.getPitch();
                        float yaw = controller.getYaw();
                        float thrustAbsolute = controller.getThrustAbsolute();
                        if (assisted && controller instanceof AbstractController) {
                            thrustAbsolute = ((AbstractController) controller).getAssistedThrustAbsolute();
                        }
                        boolean carefree = (mode != PosHoldTelemetry.FLIGHT_MODE_POSHOLD)
                                && mainActivity.isCarefreeMode();
                        if (heightHold) {
                            float targetHeight = controller.getTargetHeight();
                            sendPacket(new ZDistancePacket(roll, pitch, yaw, targetHeight));
                        } else {
                            int thrInt = Math.max(0, Math.min(65535, Math.round(thrustAbsolute)));
                            sendPacket(new CommanderPacket(roll, pitch, yaw, (char) thrInt,
                                    xmode, carefree));
                        }
                    }
                    try {
                        Thread.sleep(udpTinyDrone ? 33L : 20L);
                    } catch (InterruptedException e) {
                        Log.d(LOG_TAG, "SendJoystickDataThread was interrupted.");
                        break;
                    }
                }
            }
        }, "TinyDrone-ctrl-tx");
        mSendJoystickDataThread.start();
    }

    public void connectCrazyradio(int radioChannel, int radioDatarate, File mCacheDir) {
        Log.d(LOG_TAG, "connectCrazyradio()");
        disconnect();
        mDriver = null;
        try {
            mDriver = new RadioDriver(new UsbLinkAndroid(mainActivity));
        } catch (IllegalArgumentException e) {
            Log.d(LOG_TAG, e.getMessage());
            mainActivity.showToastie(e.getMessage());
        } catch (IOException e) {
            Log.e(LOG_TAG, e.getMessage());
            mainActivity.showToastie(e.getMessage());
        }
        connect(mCacheDir, new ConnectionData(radioChannel, radioDatarate));
    }

    public void connectUDP(File cacheDir) {
        Log.d(LOG_TAG, "connectUDP()");
        TinyDroneLog.write("PRESENTER", "connectUDP entered");
        disconnect();
        resetFlightTelemetryState();
        TinyDroneLog.write("PRESENTER", "Previous connection disconnected");
        mDriver = new EspUdpDriver(mainActivity);
        TinyDroneLog.write("PRESENTER", "EspUdpDriver constructed");
        connect(cacheDir, null);
    }

    public void connectBle(boolean writeWithResponse, File mCacheDir) {
        Log.d(LOG_TAG, "connectBle()");
        disconnect();
        mDriver = null;
        mDriver = new BleLink(mainActivity, writeWithResponse);
        connect(mCacheDir, null);
    }

    private void connect(File mCacheDir, ConnectionData connectionData) {
        if (mDriver != null) {
            TinyDroneLog.write("PRESENTER", "Creating Crazyflie and starting driver connection");
            mDriver.addConnectionListener(crazyflieConnectionAdapter);

            mCrazyflie = new Crazyflie(mDriver, mCacheDir);
            if (mDriver instanceof RadioDriver) {
                mCrazyflie.setConnectionData(connectionData);
            }
            mCrazyflie.connect();

            if (mCrazyflie != null) {
                mConsoleListener = new ConsoleListener();
                mConsoleListener.setMainActivity(mainActivity);
                mCrazyflie.addDataListener(mConsoleListener);
            }
        } else if (mainActivity != null) {
            mainActivity.showToastie("Cannot connect: Crazyradio not attached and Bluetooth LE not available");
        }
    }

    EspUdpDriver getDiagnosticDriver() {
        return mDriver instanceof EspUdpDriver && mDriver.isConnected() ? (EspUdpDriver) mDriver : null;
    }

    public void disconnect() {
        if (mDriver instanceof EspUdpDriver) {
            FlightDiagnostics recorder = ((EspUdpDriver) mDriver).diagnostics;
            if (recorder != null) recorder.recording = false;
        }
        Log.d(LOG_TAG, "disconnect()");
        if (mSendJoystickDataThread != null) {
            mSendJoystickDataThread.interrupt();
            mSendJoystickDataThread = null;
        }

        if (mCrazyflie != null) {
            mCrazyflie.removeDataListener(mConsoleListener);
            mCrazyflie.disconnect();
            mCrazyflie = null;
        }

        if (mDriver != null) {
            mDriver.removeConnectionListener(crazyflieConnectionAdapter);
        }

        resetFlightTelemetryState();
        if (mainActivity != null) {
            mainActivity.onUdpLinkConnected(false);
            mainActivity.setLinkQualityText("N/A");
        }
    }

    public void updateRuntimeFlightMode(int flightMode) {
        mCurrentFlightMode = flightMode;
    }

    public void onFlightTelemetry(int flightMode, int ridOperationState) {
        mCurrentFlightMode = flightMode;
        if (mainActivity != null) {
            mainActivity.onLegacyUdpFlightTelemetry(flightMode, ridOperationState);
        }
    }

    private void resetFlightTelemetryState() {
        if (mainActivity != null) {
            mainActivity.onConnectionReset();
        }
    }

    public void enableAltHoldMode(boolean hover) {
        if (mCrazyflie != null && mCrazyflie.getDriver() instanceof RadioDriver && mainActivity.getController() instanceof GamepadController) {
            if (isZrangerAvailable) {
                heightHold = hover;
                if (!hover) {
                    ((GamepadController) mainActivity.getController()).setTargetHeight(AbstractController.INITIAL_TARGET_HEIGHT);
                }
            } else {
                mCrazyflie.setParamValue("flightmode.althold", hover ? 1 : 0);
            }
        }
    }

    public void runAltAction(String action) {
        Log.i(LOG_TAG, "runAltAction: " + action);
        if (mCrazyflie != null) {
            if ("ring.headlightEnable".equalsIgnoreCase(action)) {
                mHeadlightToggle = !mHeadlightToggle;
                mCrazyflie.setParamValue(action, mHeadlightToggle ? 1 : 0);
                if (mainActivity != null) mainActivity.toggleHeadlightButtonColor(mHeadlightToggle);
            } else if ("ring.effect".equalsIgnoreCase(action)) {
                Log.i(LOG_TAG, "Ring effect: " + mRingEffect);
                mCrazyflie.setParamValue(action, mRingEffect);
                mRingEffect++;
                mRingEffect = (mRingEffect > mNoRingEffect) ? 0 : mRingEffect;
            } else if (action.startsWith("sound.effect")) {
                String[] split = action.split(":");
                Log.i(LOG_TAG, "Sound effect: " + split[1]);
                mCrazyflie.setParamValue(split[0], mSoundToggle ? Integer.parseInt(split[1]) : 0);
                mSoundToggle = !mSoundToggle;
            }
        } else {
            Log.d(LOG_TAG, "runAltAction - crazyflie is null");
        }
    }

    public Crazyflie getCrazyflie() {
        return mCrazyflie;
    }

    private LogAdapter standardLogAdapter = new LogAdapter() {

        public void logDataReceived(LogConfig logConfig, Map<String, Number> data, int timestamp) {
            super.logDataReceived(logConfig, data, timestamp);

            if ("Standard".equals(logConfig.getName()) && mainActivity != null) {
                final float battery = (float) data.get("pm.vbat");
                mainActivity.setBatteryLevel(battery);
            }
        }
    };

    private LogConfig createDefaultLogConfig() {
        LogConfig logConfigStandard = new LogConfig("Standard", 1000);
        logConfigStandard.addVariable("pm.vbat", VariableType.FLOAT);
        return logConfigStandard;
    }

    private void startLogConfigs(LogConfig logConfig) {
        if (mLogg == null || logConfig == null) return;
        mLogg.addLogListener(standardLogAdapter);
        mLogg.addConfig(logConfig);
        mLogg.start(logConfig);
    }

    private void stopLogConfigs(LogConfig logConfig) {
        if (mLogg == null || logConfig == null) return;
        mLogg.stop(logConfig);
        mLogg.delete(logConfig);
        mLogg.removeLogListener(standardLogAdapter);
    }
}
