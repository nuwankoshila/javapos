package com.smartpos.hardware;

import com.fazecast.jSerialComm.SerialPort;
import com.fazecast.jSerialComm.SerialPortDataListener;
import com.fazecast.jSerialComm.SerialPortEvent;
import javafx.application.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * BarcodeScanner – Universal barcode scanner support.
 *
 * <p>Supports TWO modes simultaneously:
 *
 * <h2>Mode 1: Keyboard Wedge (USB HID) – Most Common</h2>
 * <p>USB barcode scanners appear as a keyboard to the OS. They type the barcode
 * digits followed by Enter. This is handled by monitoring JavaFX key events on
 * any focused text field via {@link #attachToTextField(javafx.scene.control.TextField, Consumer)}.
 *
 * <p>The POS search field already works with these scanners — when 8–13 digits
 * are typed rapidly (< 100ms per key), the scanner mode is detected and
 * the full barcode is submitted automatically.
 *
 * <h2>Mode 2: Serial COM Port Scanners (RS-232)</h2>
 * <p>Older or industrial scanners connect via RS-232/COM port. Use
 * {@link #startSerialScanner(String, int, Consumer)} to listen on a COM port.
 *
 * <h2>Smart keyboard-wedge detection</h2>
 * <p>The POS already treats rapid numeric input as a barcode scan. This class
 * adds an additional interceptor that:
 * <ul>
 *   <li>Monitors keystroke timing (< 80ms between keys = scanner, not human)</li>
 *   <li>Collects the digits into a buffer</li>
 *   <li>Fires the callback when Enter is received or when the buffer reaches 13+ chars</li>
 *   <li>Works regardless of which field has focus</li>
 * </ul>
 */
public final class BarcodeScanner {

    private static final Logger log = LoggerFactory.getLogger(BarcodeScanner.class);

    /** Max time between keystrokes to be considered a scanner input (ms). */
    private static final long SCANNER_THRESHOLD_MS = 80;

    /** Min barcode length to process. */
    private static final int MIN_BARCODE_LENGTH = 4;

    private static final List<Consumer<String>> globalListeners = new ArrayList<>();
    private static SerialPort activeSerialPort;
    private static final AtomicBoolean serialRunning = new AtomicBoolean(false);

    // Keyboard-wedge state
    private static final StringBuilder scanBuffer = new StringBuilder();
    private static long lastKeyTime = 0;

    private BarcodeScanner() {}

    // ── Global keyboard-wedge interceptor ─────────────────────────────────────

    /**
     * Install a global JavaFX key event filter on a scene.
     * Intercepts rapid keyboard input from USB HID scanners.
     * Call once per Scene after it is shown.
     *
     * @param scene     the JavaFX scene to monitor
     * @param callback  called on the FX thread with the scanned barcode string
     */
    public static void installGlobalInterceptor(javafx.scene.Scene scene,
                                                 Consumer<String> callback) {
        globalListeners.add(callback);
        scene.addEventFilter(javafx.scene.input.KeyEvent.KEY_TYPED, event -> {
            handleKeystroke(event.getCharacter(), callback);
        });
        log.info("Global barcode scanner interceptor installed on scene");
    }

    private static synchronized void handleKeystroke(String character, Consumer<String> callback) {
        long now = System.currentTimeMillis();
        long gap  = now - lastKeyTime;
        lastKeyTime = now;

        // If gap too large, it's human typing – reset buffer
        if (gap > SCANNER_THRESHOLD_MS * 3 && scanBuffer.length() > 0) {
            // Don't clear — user might be manually typing a barcode
            if (gap > 500) scanBuffer.setLength(0);
        }

        char ch = character.isEmpty() ? 0 : character.charAt(0);

        if (ch == '\n' || ch == '\r') {
            // Enter = end of barcode scan
            String barcode = scanBuffer.toString().trim();
            scanBuffer.setLength(0);
            if (barcode.length() >= MIN_BARCODE_LENGTH) {
                log.debug("Keyboard-wedge barcode: '{}'", barcode);
                Platform.runLater(() -> callback.accept(barcode));
            }
        } else if (Character.isLetterOrDigit(ch) || ch == '-' || ch == '_') {
            scanBuffer.append(ch);
            // Auto-fire if buffer is 13 chars and all digits (EAN-13)
            if (scanBuffer.length() == 13 && isAllDigits(scanBuffer.toString()) && gap < SCANNER_THRESHOLD_MS) {
                String barcode = scanBuffer.toString();
                scanBuffer.setLength(0);
                log.debug("Auto-detected EAN-13: '{}'", barcode);
                Platform.runLater(() -> callback.accept(barcode));
            }
        }
    }

    // ── TextField attachment (simpler API) ─────────────────────────────────────

    /**
     * Attach scanner detection to a specific TextField.
     * When scanner input is detected (rapid keystrokes + Enter), the callback fires.
     * The TextField is also cleared after a scan for clean input.
     *
     * @param field     the search/barcode TextField
     * @param onScanned called with the barcode string
     */
    public static void attachToTextField(javafx.scene.control.TextField field,
                                          Consumer<String> onScanned) {
        final StringBuilder buf = new StringBuilder();
        final long[] lastTime   = {0};

        field.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, event -> {
            long now = System.currentTimeMillis();
            long gap = now - lastTime[0];
            lastTime[0] = now;

            if (event.getCode() == javafx.scene.input.KeyCode.ENTER) {
                String text = field.getText().trim();
                if (!text.isEmpty() && gap < SCANNER_THRESHOLD_MS * 10) {
                    // Likely a scan
                    log.debug("TextField scan: '{}'", text);
                    onScanned.accept(text);
                    event.consume();
                }
            }
        });

        log.debug("Scanner attached to TextField");
    }

    // ── Serial port scanner ────────────────────────────────────────────────────

    /**
     * List all available serial/COM ports.
     * Returns port names like "COM1", "COM3", "/dev/ttyUSB0", etc.
     */
    public static List<String> listSerialPorts() {
        List<String> ports = new ArrayList<>();
        for (SerialPort port : SerialPort.getCommPorts()) {
            ports.add(port.getSystemPortName() + " – " + port.getDescriptivePortName());
        }
        return ports;
    }

    /**
     * Start listening on a serial COM port for barcode data.
     *
     * @param portName  e.g. "COM3" or "/dev/ttyUSB0"
     * @param baudRate  typically 9600 for RS-232 scanners
     * @param onScanned callback fired on FX thread with the barcode
     * @return true if opened successfully
     */
    public static boolean startSerialScanner(String portName, int baudRate,
                                              Consumer<String> onScanned) {
        stopSerialScanner();

        SerialPort port = SerialPort.getCommPort(portName);
        port.setBaudRate(baudRate);
        port.setNumDataBits(8);
        port.setNumStopBits(SerialPort.ONE_STOP_BIT);
        port.setParity(SerialPort.NO_PARITY);
        port.setComPortTimeouts(SerialPort.TIMEOUT_READ_SEMI_BLOCKING, 0, 0);

        if (!port.openPort()) {
            log.error("Failed to open serial port: {}", portName);
            return false;
        }

        activeSerialPort = port;
        serialRunning.set(true);

        // Start reader thread
        Thread reader = new Thread(() -> {
            StringBuilder buf = new StringBuilder();
            byte[] b = new byte[1];
            log.info("Serial scanner listening on {} @ {}bps", portName, baudRate);

            while (serialRunning.get() && port.isOpen()) {
                try {
                    int read = port.readBytes(b, 1);
                    if (read > 0) {
                        char ch = (char) b[0];
                        if (ch == '\n' || ch == '\r') {
                            String barcode = buf.toString().trim();
                            buf.setLength(0);
                            if (barcode.length() >= MIN_BARCODE_LENGTH) {
                                log.debug("Serial scan: '{}'", barcode);
                                Platform.runLater(() -> onScanned.accept(barcode));
                            }
                        } else {
                            buf.append(ch);
                        }
                    }
                } catch (Exception e) {
                    if (serialRunning.get()) log.warn("Serial read error: {}", e.getMessage());
                }
            }
            log.info("Serial scanner stopped");
        }, "serial-scanner");
        reader.setDaemon(true);
        reader.start();
        return true;
    }

    /**
     * Stop the serial scanner and close the port.
     */
    public static void stopSerialScanner() {
        serialRunning.set(false);
        if (activeSerialPort != null && activeSerialPort.isOpen()) {
            activeSerialPort.closePort();
            activeSerialPort = null;
        }
    }

    // ── Status ─────────────────────────────────────────────────────────────────

    public static boolean isSerialScannerRunning() { return serialRunning.get(); }

    // ── Helper ─────────────────────────────────────────────────────────────────

    private static boolean isAllDigits(String s) {
        for (char c : s.toCharArray()) if (!Character.isDigit(c)) return false;
        return !s.isEmpty();
    }
}
