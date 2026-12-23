/*
 * (C) Copyright 2015 by fr3ts0n <erwin.scheuch-heilig@gmx.at>
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License as
 * published by the Free Software Foundation; either version 2 of
 * the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place, Suite 330, Boston,
 * MA 02111-1307 USA
 */

package com.fr3ts0n.ecu.gui.androbd;

import static android.bluetooth.BluetoothDevice.ADDRESS_TYPE_PUBLIC;
import static android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.SearchManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.preference.PreferenceManager;
import android.util.SparseBooleanArray;
import android.view.ActionMode;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.Toast;
import android.window.OnBackInvokedCallback;

import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.app.ActivityCompat;
import androidx.core.content.FileProvider;

import com.fr3ts0n.androbd.plugin.Plugin;
import com.fr3ts0n.androbd.plugin.mgr.PluginManager;
import com.fr3ts0n.ecu.EcuCodeItem;
import com.fr3ts0n.ecu.EcuDataItem;
import com.fr3ts0n.ecu.EcuDataItems;
import com.fr3ts0n.ecu.EcuDataPv;
import com.fr3ts0n.ecu.prot.obd.ElmProt;
import com.fr3ts0n.ecu.prot.obd.ObdProt;
import com.fr3ts0n.pvs.ProcessVar;
import com.fr3ts0n.pvs.PvChangeEvent;
import com.fr3ts0n.pvs.PvChangeListener;
import com.fr3ts0n.pvs.PvList;

import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.Timer;
import java.util.TimerTask;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

/**
 * Main Activity for AndrOBD app
 */
public class MainActivity extends PluginManager
        implements PvChangeListener,
        AdapterView.OnItemLongClickListener,
        PropertyChangeListener,
        SharedPreferences.OnSharedPreferenceChangeListener,
        AbsListView.MultiChoiceModeListener
{
    /**
     * Key names for preferences
     */
    public static final String DEVICE_NAME = "device_name";
    public static final String TOAST = "toast";
    public static final String PREF_AUTOHIDE = "autohide_toolbar";
    public static final String PREF_FULLSCREEN = "full_screen";
    public static final String PREF_AUTOHIDE_DELAY = "autohide_delay";
    /**
     * Message types sent from the BluetoothChatService Handler
     */
    public static final int MESSAGE_STATE_CHANGE = 1;
    public static final int MESSAGE_FILE_READ = 2;
    public static final int MESSAGE_DEVICE_NAME = 4;
    public static final int MESSAGE_TOAST = 5;
    public static final int MESSAGE_UPDATE_VIEW = 7;
    public static final int MESSAGE_TOOLBAR_VISIBLE = 12;
    /**
     * Mapping list from Plugin.CsvField to EcuDataPv.key
     */
    static final Object[] csvFidMap =
    {
        EcuDataPv.FID_MNEMONIC,
        EcuDataPv.FIELDS[EcuDataPv.FID_DESCRIPT],
        EcuDataPv.FID_MIN,
        EcuDataPv.FID_MAX,
        EcuDataPv.FIELDS[EcuDataPv.FID_UNITS]
    };
    private static final String DEVICE_ADDRESS = "device_address";
    private static final String DEVICE_PORT = "device_port";
    private static final String MEASURE_SYSTEM = "measure_system";
    /** legacy boolean preference key, kept only to migrate existing users' choice */
    private static final String NIGHT_MODE = "night_mode";
    /** tri-state theme preference key: "system", "light" or "dark" */
    private static final String THEME_MODE = "theme_mode";
    private static final String ELM_ADAPTIVE_TIMING = "adaptive_timing_mode";
    private static final String ELM_RESET_ON_NRC = "elm_reset_on_nrc";
    private static final String PREF_USE_LAST = "USE_LAST_SETTINGS";
    private static final String PREF_OVERLAY = "toolbar_overlay";
    private static final String PREF_DATA_DISABLE_MAX = "data_disable_max";
    private static final int MESSAGE_FILE_WRITTEN = 3;
    protected static final int MESSAGE_DATA_ITEMS_CHANGED = 6;
    private static final int MESSAGE_OBD_STATE_CHANGED = 8;
    private static final int MESSAGE_OBD_NUMCODES = 9;
    private static final int MESSAGE_OBD_ECUS = 10;
    private static final int MESSAGE_OBD_NRC = 11;
    private static final String TAG = "AndrOBD";
    /**
     * internal Intent request codes
     */
    private static final int REQUEST_CONNECT_DEVICE_SECURE = 1;
    private static final int REQUEST_CONNECT_DEVICE_INSECURE = 2;
    private static final int REQUEST_ENABLE_BT = 3;
    private static final int REQUEST_SELECT_FILE = 4;
    private static final int REQUEST_SETTINGS = 5;
    private static final int REQUEST_CONNECT_DEVICE_USB = 6;
    private static final int REQUEST_GRAPH_DISPLAY_DONE = 7;
    private static final int REQUEST_BT_PERMISSIONS = 8;
    private static final int REQUEST_NOTIFICATIONS = 9;
    /**
     * app exit parameters
     */
    private static final int EXIT_TIMEOUT = 2500;
    /**
     * time between display updates to represent data changes
     */
    private static final int DISPLAY_UPDATE_TIME = 250;
    private static final String LOG_MASTER = "log_master";
    private static final String KEEP_SCREEN_ON = "keep_screen_on";
    private static final String ELM_CUSTOM_INIT_CMDS = "elm_custom_init_cmds";
    /**
     * Logging
     */
    private static final Logger rootLogger = Logger.getLogger("");
    private static final Logger log = Logger.getLogger(TAG);
    /**
     * Timer for display updates
     */
    private static Timer updateTimer;
    /**
     * empty string set as default parameter
     */
    private static final Set<String> emptyStringSet = new HashSet<>();
    /**
     * Container for Plugin-provided data
     */
    public static PvList mPluginPvs = new PvList();
    /**
     * app preferences ...
     */
    static SharedPreferences prefs;
    /**
     * dialog builder
     */
    private static AlertDialog.Builder dlgBuilder;
    /**
     * Local Bluetooth adapter
     */
    private static BluetoothAdapter mBluetoothAdapter = null;
    /**
     * Name of the connected BT device
     */
    private static String mConnectedDeviceName = null;
    /**
     * menu object
     */
    private static Menu menu;
    /**
     * Data list adapters
     */
    private static ObdItemAdapter mPidAdapter;
    private static VidItemAdapter mVidAdapter;
    private static TidItemAdapter mTidAdapter;
    private static DfcItemAdapter mDfcAdapter;
    private static PluginDataAdapter mPluginDataAdapter;
    private static ObdItemAdapter currDataAdapter;

    /** PID list adapter (used by the logs screen to chart measurements) */
    static ObdItemAdapter getPidAdapter()
    {
        return mPidAdapter;
    }
    /**
     * initial state of bluetooth adapter
     */
    private static boolean initialBtStateEnabled = false;
    /**
     * last time of back key pressed
     */
    private static long lastBackPressTime = 0;
    /**
     * toast for showing exit message
     */
    private static Toast exitToast = null;

    /**
     * Flag to temporarily ignore NRCs
     * This flag ist used to temporarily allow negative OBD responses without issuing an error message.
     * i.e. un-supported mode 0x0A for DFC reading
     */
    private static boolean ignoreNrcs = false;

    /**
     * handler for freeze frame selection
     */
    private final AdapterView.OnItemSelectedListener ff_selected = new AdapterView.OnItemSelectedListener()
    {
        @Override
        public void onItemSelected(AdapterView<?> parent, View view, int position, long id)
        {
            CommService.elm.setFreezeFrame_Id(position);
        }

        @Override
        public void onNothingSelected(AdapterView<?> parent)
        {

        }
    };
    /**
     * Member object for the BT comm services
     */
    private CommService mCommService = null;
    
    /**
     * file helper
     */
    private FileHelper fileHelper;
    /**
     * the local list view
     */
    private View mListView;
    /**
     * current data view mode
     */
    private DATA_VIEW_MODE dataViewMode = DATA_VIEW_MODE.LIST;
    /**
     * AutoHider for the toolbar
     */
    private AutoHider toolbarAutoHider;
    /**
     * ExecutorService for background I/O operations
     */
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    /**
     * log file handler
     */
    private FileHandler logFileHandler;
    /**
     * current OBD service
     */
    private int obdService = ElmProt.OBD_SVC_NONE;
    /**
     * current operating mode
     */
    private MODE mode = MODE.OFFLINE;
    /**
     * Handle message requests using modern Handler implementation
     * Compatible with both old and new Android versions
     */
    @SuppressLint("HandlerLeak")
    private transient final Handler mHandler = new Handler(Looper.getMainLooper())
    {
        @Override
        public void handleMessage(Message msg)
        {
            try
            {
                PropertyChangeEvent evt;

                // log trace message for received handler notification event
                log.log(Level.FINEST, String.format("Handler notification: %s", msg.toString()));

                switch (msg.what)
                {
                    case MESSAGE_STATE_CHANGE:
                        // log trace message for received handler notification event
                        log.log(Level.FINEST, String.format("State change: %s", msg.toString()));
                        switch ((CommService.STATE) msg.obj)
                        {
                            case CONNECTED:
                                onConnect();
                                break;

                            case CONNECTING:
                                setStatus(R.string.title_connecting);
                                break;

                            default:
                                onDisconnect();
                                break;
                        }
                        break;

                    case MESSAGE_FILE_WRITTEN:
                        break;

                    // data has been read - finish up
                    case MESSAGE_FILE_READ:
                        // set listeners for data structure changes
                        setDataListeners();
                        // set adapters data source to loaded list instances
                        mPidAdapter.setPvList(ObdProt.PidPvs);
                        mVidAdapter.setPvList(ObdProt.VidPvs);
                        mTidAdapter.setPvList(ObdProt.VidPvs);
                        mDfcAdapter.setPvList(ObdProt.tCodes);
                        // set OBD data mode to the one selected by input file
                        setObdService(CommService.elm.getService(), getString(R.string.saved_data));
                        // Check if last data selection shall be restored
                        if (obdService == ObdProt.OBD_SVC_DATA)
                        {
                            checkToRestoreLastDataSelection();
                            checkToRestoreLastViewMode();
                        }
                        break;

                    case MESSAGE_DEVICE_NAME:
                        // save the connected device's name
                        mConnectedDeviceName = msg.getData().getString(DEVICE_NAME);
                        Toast.makeText(getApplicationContext(),
                                getString(R.string.connected_to) + mConnectedDeviceName,
                                Toast.LENGTH_SHORT).show();
                        break;

                    case MESSAGE_TOAST:
                        Toast.makeText(getApplicationContext(),
                                msg.getData().getString(TOAST),
                                Toast.LENGTH_SHORT).show();
                        break;

                    case MESSAGE_DATA_ITEMS_CHANGED:
                        PvChangeEvent event = (PvChangeEvent) msg.obj;
                        switch (event.getType())
                        {
                            case PvChangeEvent.PV_ADDED:
                                currDataAdapter.setPvList(currDataAdapter.pvs);
                                try
                                {
                                    if (event.getSource() == ObdProt.PidPvs)
                                    {
                                        // append plugin measurements to data list
                                        currDataAdapter.addAll(mPluginPvs.values());
                                        // Check if last data selection shall be restored
                                        checkToRestoreLastDataSelection();
                                        checkToRestoreLastViewMode();
                                    }
                                } catch (Exception e)
                                {
                                    log.log(Level.FINER, "Error adding PV", e);
                                }
                                break;

                            case PvChangeEvent.PV_CLEARED:
                                currDataAdapter.clear();
                                break;
                        }
                        break;

                    case MESSAGE_UPDATE_VIEW:
                        getListView().invalidateViews();
                        break;

                    // handle state change in OBD protocol
                    case MESSAGE_OBD_STATE_CHANGED:
                        evt = (PropertyChangeEvent) msg.obj;
                        ElmProt.STAT state = (ElmProt.STAT) evt.getNewValue();
                        /* Show ELM status only in ONLINE mode */
                        if (getMode() != MODE.DEMO)
                        {
                            lastElmStatusText = getResources().getStringArray(R.array.elmcomm_states)[state
                                    .ordinal()];
                            setStatus(lastElmStatusText);
                            updateConnectButton();
                        }
                        // if last selection shall be restored ...
                        if (istRestoreWanted(PRESELECT.LAST_SERVICE))
                        {
                            if (state == ElmProt.STAT.ECU_DETECTED)
                            {
                                setObdService(prefs.getInt(PRESELECT.LAST_SERVICE.toString(), 0),
                                        null);
                            }
                        }
                        break;

                    // handle change in number of fault codes
                    case MESSAGE_OBD_NUMCODES:
                        evt = (PropertyChangeEvent) msg.obj;
                        setNumCodes((Integer) evt.getNewValue());
                        break;

                    // handle ECU detection event
                    case MESSAGE_OBD_ECUS:
                        evt = (PropertyChangeEvent) msg.obj;
                        selectEcu((Set<Integer>) evt.getNewValue());
                        break;

                    // handle negative result code from OBD protocol
                    case MESSAGE_OBD_NRC:
                        // show error dialog ...
                        if(! ignoreNrcs)
                        {
                            evt = (PropertyChangeEvent) msg.obj;
                            ObdProt.NRC nrc = (ObdProt.NRC) evt.getOldValue();
                            String nrcMsg = (String) evt.getNewValue();
                            switch (nrc.disp)
                            {
                                case ERROR:
                                    dlgBuilder
                                        .setIcon(android.R.drawable.ic_dialog_alert)
                                        .setTitle(R.string.obd_error)
                                        .setMessage(nrcMsg)
                                        .setPositiveButton(null, null)
                                        .show();
                                    break;
                                // Display warning (with confirmation)
                                case WARN:
                                    dlgBuilder
                                        .setIcon(android.R.drawable.ic_dialog_info)
                                        .setTitle(R.string.obd_error)
                                        .setMessage(nrcMsg)
                                        .setPositiveButton(null, null)
                                        .show();
                                    break;
                                // Display notification (no confirmation)
                                case NOTIFY:
                                    Toast.makeText(getApplicationContext(),
                                        nrcMsg,
                                        Toast.LENGTH_SHORT).show();
                                    break;

                                case HIDE:
                                default:
                                    // intentionally ignore
                            }
                        }
                        break;

                    // set toolbar visibility
                    case MESSAGE_TOOLBAR_VISIBLE:
                        Boolean visible = (Boolean) msg.obj;
                        // log action
                        log.fine(String.format("ActionBar: %s", visible ? "show" : "hide"));
                        // set action bar visibility
                        final ActionBar ab = getSupportActionBar();
                        if (ab != null)
                        {
                            if (visible)
                            {
                                ab.show();
                            } else
                            {
                                ab.hide();
                            }
                        }
                        break;
                }
            } catch (Exception ex)
            {
                log.log(Level.SEVERE, "Error in mHandler", ex);
            }
        }
    };

    /**
     * Set fixed PIDs for protocol to specified list of PIDs
     *
     * @param pidNumbers List of PIDs
     */
    public static void setFixedPids(Set<Integer> pidNumbers)
    {
        int[] pids = new int[pidNumbers.size()];
        int i = 0;
        for (Integer pidNum : pidNumbers)
        {
            pids[i++] = pidNum;
        }
        Arrays.sort(pids);
        // set protocol fixed PIDs
        ObdProt.setFixedPid(pids);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState)
    {
        // Apply locale before anything else
        SettingsActivity.applyLocale(this);

        // for compatibility with newer SDK builds
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(PRIORITY_DEFAULT, new OnBackInvokedCallback() {
                @Override
                public void onBackInvoked() {
                    onBackPressed();
                }
            });
        }
        requestWindowFeature(Window.FEATURE_PROGRESS);

        // get preferences
        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        applyThemeMode(false);

        // instantiate superclass
        super.onCreate(savedInstanceState);

        dlgBuilder = new AlertDialog.Builder(this);

        // get preferences
        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        // the screen must not lock while the app is in use: enable it once on
        // installations which already stored the old default (off)
        if (!prefs.getBoolean("jpp_keep_screen_on_applied", false))
        {
            prefs.edit()
                    .putBoolean(KEEP_SCREEN_ON, true)
                    .putBoolean("jpp_keep_screen_on_applied", true)
                    .apply();
        }
        // register for later changes
        prefs.registerOnSharedPreferenceChangeListener(this);

        // Overlay feature has to be set before window content is set
        if (prefs.getBoolean(PREF_AUTOHIDE, false)
                && prefs.getBoolean(PREF_OVERLAY, false))
        {
            getWindow().requestFeature(Window.FEATURE_ACTION_BAR_OVERLAY);
        }

        // Set up all data adapters
        mPidAdapter = new ObdItemAdapter(this, R.layout.obd_item, ObdProt.PidPvs);
        mVidAdapter = new VidItemAdapter(this, R.layout.obd_item, ObdProt.VidPvs);
        mTidAdapter = new TidItemAdapter(this, R.layout.obd_item, ObdProt.VidPvs);
        mDfcAdapter = new DfcItemAdapter(this, R.layout.obd_item, ObdProt.tCodes);
        mPluginDataAdapter = new PluginDataAdapter(this, R.layout.obd_item, mPluginPvs);
        currDataAdapter = mPidAdapter;

        // get list view
        mListView = getWindow().getLayoutInflater().inflate(R.layout.obd_list, null);

        // Log program startup
        log.info(String.format("%s %s starting",
                getString(R.string.app_name),
                getString(R.string.app_version)));

        // update all settings from preferences
        onSharedPreferenceChanged(prefs, null);

        // set up logging system
        setupLoggers();

        // create file helper instance
        fileHelper = new FileHelper(this);
        // set listeners for data structure changes
        setDataListeners();
        // automate elm status display
        CommService.elm.addPropertyChangeListener(this);

        // set up action bar
        final ActionBar actionBar = getSupportActionBar();
        if (actionBar != null)
        {
            actionBar.setDisplayShowTitleEnabled(true);
            actionBar.show(); // Ensure action bar is visible
        }
        // start automatic toolbar hider
        setAutoHider(prefs.getBoolean(PREF_AUTOHIDE, false));

        // set content view
        setContentView(R.layout.startup_layout);
        
        // Ensure menus are properly created and visible
        invalidateOptionsMenu();

        // handle VIEW file intent
        if("android.intent.action.VIEW".equals(getIntent().getAction())) {
            setMode(MODE.FILE);
            Uri uri = getIntent().getData();
            loadDataFromUri(uri);
            return;
        }

        // override comm medium with USB connect intent
        if ("android.hardware.usb.action.USB_DEVICE_ATTACHED".equals(getIntent().getAction()))
        {
            CommService.medium = CommService.MEDIUM.USB;
        }

        // always know the bluetooth adapter, so CONNECT works for any medium change
        mBluetoothAdapter = BluetoothAdapter.getDefaultAdapter();

        // Request POST_NOTIFICATIONS permission on API 33+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
            }
        }

        initSelectedMode();
    }

    /**
     * Initialize selected operation mode mode
     */
    protected void initSelectedMode()
    {
        try
        {
            switch (CommService.medium) {
                case DEMO:
                    setMode(MODE.DEMO);
                    break;

                case BLE:
                case BLUETOOTH:
                    // Get local Bluetooth adapter
                    mBluetoothAdapter = BluetoothAdapter.getDefaultAdapter();
                    log.fine("Adapter: " + mBluetoothAdapter);

                    // Collect missing BT/location permissions and request them all at once
                    ArrayList<String> missingPermissions = new ArrayList<>();
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        // API 31+: new Bluetooth permissions replace location for scanning
                        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) {
                            log.warning("permission.BLUETOOTH_SCAN missing");
                            missingPermissions.add(Manifest.permission.BLUETOOTH_SCAN);
                        }
                        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                            log.warning("permission.BLUETOOTH_CONNECT missing");
                            missingPermissions.add(Manifest.permission.BLUETOOTH_CONNECT);
                        }
                    } else {
                        // API 23-30: location permission required for BT/BLE scan
                        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                            log.warning("permission.ACCESS_FINE_LOCATION missing");
                            missingPermissions.add(Manifest.permission.ACCESS_FINE_LOCATION);
                        }
                    }
                    if (!missingPermissions.isEmpty()) {
                        ActivityCompat.requestPermissions(this, missingPermissions.toArray(new String[0]), REQUEST_BT_PERMISSIONS);
                        return;
                    }

                    // If BT is not on, request that it be enabled.
                    if (getMode() != MODE.DEMO && mBluetoothAdapter != null)
                    {
                        // remember initial bluetooth state
                        initialBtStateEnabled = mBluetoothAdapter.isEnabled();
                        if (!initialBtStateEnabled)
                        {
                            // request to enable bluetooth
                            Intent enableIntent = new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE);
                            startActivityForResult(enableIntent, REQUEST_ENABLE_BT);
                        }
                        else
                        {
                            // last device to be auto-connected?
                            if(istRestoreWanted(PRESELECT.LAST_DEV_ADDRESS))
                            {
                                // auto-connect ...
                                setMode(MODE.ONLINE);
                            }
                            else
                            {
                                // leave "connect" action to the user
                            }
                        }
                    }
                    break;

                case USB:
                case NETWORK:
                    setMode(MODE.ONLINE);
                    break;
            }
        }
        catch (Exception ex)
        {
            log.log(Level.WARNING, "initSelectedMode:", ex);
        }
   }

    /**
     * Handler for application start event
     */
    @Override
    public void onStart()
    {
        super.onStart();
    }

    /**
     * Handle permission request results.
     * Retries BT/BLE mode initialisation once the required permissions are granted.
     */
    @Override
    public void onRequestPermissionsResult(int requestCode,
                                           @androidx.annotation.NonNull String[] permissions,
                                           @androidx.annotation.NonNull int[] grantResults)
    {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_BT_PERMISSIONS) {
            boolean allGranted = true;
            for (int result : grantResults) {
                if (result != PackageManager.PERMISSION_GRANTED) {
                    allGranted = false;
                    break;
                }
            }
            if (allGranted) {
                if (pendingConnect) {
                    // continue the connect the user requested with the CONNECT button
                    startConnection();
                } else {
                    initSelectedMode();
                }
            } else {
                pendingConnect = false;
                Toast.makeText(this, R.string.jpp_bt_permission_needed, Toast.LENGTH_LONG).show();
            }
        }
        if (requestCode == REQUEST_LOCATION && JppLocation.hasPermission(this) && adapterConnected)
        {
            TripRecorder.get().start(this);
        }
    }

    @Override protected void onPause()
    {
        super.onPause();

        // stop data display update timer
        updateTimer.cancel();
        
        // Clean up resources to prevent memory leaks
        ModernUiUtils.optimizeListView(getListView());
    }

    @Override protected void onResume()
    {
        // Apply locale on resume (in case it was changed in settings)
        SettingsActivity.applyLocale(this);

        // set up data display update timer
        updateTimer = new Timer();
        final TimerTask updateTask = new TimerTask()
        {
            @Override
            public void run()
            {
                /* forward message to update the view */
                Message msg = mHandler.obtainMessage(MainActivity.MESSAGE_UPDATE_VIEW);
                mHandler.sendMessage(msg);
            }
        };
        updateTimer.schedule(updateTask, 0, DISPLAY_UPDATE_TIME);

        super.onResume();
    }

    /*
     * (non-Javadoc)
     *
     * @see android.app.Activity#onDestroy()
     */
    @SuppressLint("MissingPermission")
    @Override
    protected void onDestroy()
    {
        // Stop toolbar hider thread
        setAutoHider(false);

        try
        {
            // Reduce ELM power consumption by setting it to sleep
            CommService.elm.goToSleep();
            // wait until message is out ...
            Thread.sleep(100, 0);
        } catch (InterruptedException e)
        {
            // do nothing
            log.log(Level.FINER, e.getLocalizedMessage());
        }

        /* don't listen to ELM data changes any more */
        removeDataListeners();
        // don't listen to ELM property changes any more
        CommService.elm.removePropertyChangeListener(this);

        // stop demo service if it was started
        setMode(MODE.OFFLINE);

        // stop communication service
        if (mCommService != null)
        {
            mCommService.stop();
        }
        
        // if bluetooth adapter was switched OFF before ...
        if (mBluetoothAdapter != null && !initialBtStateEnabled)
        {
            // ... turn it OFF again
            mBluetoothAdapter.disable();
        }

        log.info(String.format("%s %s finished",
                getString(R.string.app_name),
                getString(R.string.app_version)));

        /* remove log file handler, if available (file access was granted) */
        if (logFileHandler != null) logFileHandler.close();
        Logger.getLogger("").removeHandler(logFileHandler);

        // Shut down the background executor
        executor.shutdown();

        // Clean up view hierarchy
        ModernUiUtils.cleanupViewHierarchy(findViewById(android.R.id.content));

        super.onDestroy();
    }

    @Override
    public void setContentView(int layoutResID)
    {
        setContentView(getLayoutInflater().inflate(layoutResID, null));
    }

    @Override
    public void setContentView(View view)
    {
        super.setContentView(view);
        getListView().setOnTouchListener(toolbarAutoHider);
        // refresh start screen connect button (if this view has one)
        if (prefs != null) updateConnectButton();
    }

    /**
     * handle pressing of the BACK-KEY
     */
    @SuppressLint("GestureBackNavigation")
    public void onBackPressed()
    {
        if (getListAdapter() == pluginHandler)
        {
            setObdService(obdService, null);
        } else
        {
            if (CommService.elm.getService() != ObdProt.OBD_SVC_NONE)
            {
                if (dataViewMode != DATA_VIEW_MODE.LIST)
                {
                    setDataViewMode(DATA_VIEW_MODE.LIST);
                    checkToRestoreLastDataSelection();
                } else
                {
                    setObdService(ObdProt.OBD_SVC_NONE, null);
                }
            } else
            {
                if (lastBackPressTime < System.currentTimeMillis() - EXIT_TIMEOUT)
                {
                    exitToast =
                            Toast.makeText(this, R.string.back_again_to_exit, Toast.LENGTH_SHORT);
                    exitToast.show();
                    lastBackPressTime = System.currentTimeMillis();
                } else
                {
                    if (exitToast != null)
                    {
                        exitToast.cancel();
                    }
                    super.onBackPressed();
                }
            }
        }
    }

    /**
     * Handler for options menu creation event
     * 
     * Creates the main application menu with organized access to key features:
     * - Connection management (connect/disconnect to OBD adapter)
     * - Data operations (save/load measurement data) 
     * - Settings and configuration
     * - OBD diagnostic services (submenu)
     * 
     * Menu structure is compatible with Android 4.1+ and uses standard
     * Android menu components for maximum maintainability.
     */
    @Override
    public boolean onCreateOptionsMenu(Menu menu)
    {
        // Inflate the main menu with connection, data, and settings options
        getMenuInflater().inflate(R.menu.main, menu);
        // Inflate the OBD services submenu for diagnostic functions
        getMenuInflater().inflate(R.menu.obd_services, menu.findItem(R.id.obd_services).getSubMenu());
        MainActivity.menu = menu;
        // update menu item status for current conversion system
        setConversionSystem(EcuDataItem.cnvSystem);
        
        // Ensure menus are properly visible based on current mode
        updateMenuVisibility();
        
        return true;
    }

    /**
     * Handler for Options menu selection
     * 
     * Handles menu item selections with organized functionality:
     * - Connection Management: Connect/disconnect to OBD adapters
     * - Data Export: Save and load measurement data  
     * - Settings: Access application and OBD configuration
     * - Diagnostics: OBD service functions for vehicle diagnostics
     * 
     * Menu structure provides direct access to key features from any screen.
     * Compatible with Android 4.1+ using standard menu handling.
     */
    @Override
    public boolean onOptionsItemSelected(MenuItem item)
    {
        int id = item.getItemId();
        {
            // Display and UI Management
            if(id == R.id.day_night_mode) {
                // quick toggle: force the opposite of what's currently displayed
                boolean currentlyDark = (getResources().getConfiguration().uiMode
                        & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
                prefs.edit().putString(THEME_MODE, currentlyDark ? "light" : "dark").apply();
                return true;
            }

            // Connection Management
            if(id == R.id.secure_connect_scan) {
                setMode(MODE.ONLINE);
                return true;
            }

            if(id == R.id.disconnect) {
                userDisconnect();
                return true;
            }

            // Application Settings and Configuration
            if(id == R.id.reset_preselections) {
                clearPreselections();
                recreate();
                return true;
            }

            if(id == R.id.settings) {
                // Launch settings activity for app configuration
                Intent settingsIntent = new Intent(this, SettingsActivity.class);
                startActivityForResult(settingsIntent, REQUEST_SETTINGS);
                return true;
            }

            if(id == R.id.plugin_manager) {
                setManagerView();
                return true;
            }

            // Data Export and Management
            if(id == R.id.save) {
                // save recorded data (threaded for performance)
                fileHelper.saveDataThreaded();
                return true;
            }

            if(id == R.id.load) {
                setMode(MODE.FILE);
                selectFileToLoad();
                return true;
            }

            // OBD Diagnostic Services
            if(id == R.id.service_none) {
                setObdService(ObdProt.OBD_SVC_NONE, item.getTitle());
                return true;
            }

            if(id == R.id.service_data) {
                setObdService(ObdProt.OBD_SVC_DATA, item.getTitle());
                return true;
            }

            if(id == R.id.service_vid_data) {
                setObdService(ObdProt.OBD_SVC_VEH_INFO, item.getTitle());
                return true;
            }

            if(id == R.id.service_freezeframes) {
                setObdService(ObdProt.OBD_SVC_FREEZEFRAME, item.getTitle());
                return true;
            }

            if(id == R.id.service_testcontrol) {
                setObdService(ObdProt.OBD_SVC_CTRL_MODE, item.getTitle());
                return true;
            }

            if(id == R.id.service_codes) {
                setObdService(ObdProt.OBD_SVC_READ_CODES, item.getTitle());
                return true;
            }

            if(id == R.id.service_clearcodes) {
                clearObdFaultCodes();
                setObdService(ObdProt.OBD_SVC_READ_CODES, item.getTitle());
                return true;
            }
        }

        return super.onOptionsItemSelected(item);
    }

    @Override
    public void onItemCheckedStateChanged(ActionMode mode, int position, long id, boolean checked)
    {
        // Intentionally do nothing
    }

    @Override
    public boolean onCreateActionMode(ActionMode mode, Menu menu)
    {
        MenuInflater inflater = mode.getMenuInflater();
        inflater.inflate(R.menu.context_graph, menu);
        return true;
    }

    @Override
    public boolean onPrepareActionMode(ActionMode mode, Menu menu)
    {
        return false;
    }

    @Override
    public boolean onActionItemClicked(ActionMode mode, MenuItem item)
    {
        int id = item.getItemId();

        if(id == R.id.chart_selected) {
            setDataViewMode(DATA_VIEW_MODE.CHART);
            return true;
        }

        if(id == R.id.hud_selected) {
            setDataViewMode(DATA_VIEW_MODE.HEADUP);
            return true;
        }

        if(id == R.id.dashboard_selected) {
            setDataViewMode(DATA_VIEW_MODE.DASHBOARD);
            return true;
        }

        if(id == R.id.filter_selected) {
            setDataViewMode(DATA_VIEW_MODE.FILTERED);
            return true;
        }

        return false;
    }

    @Override
    public void onDestroyActionMode(ActionMode mode)
    {

    }

    /**
     * Handler for result messages from other activities
     */
    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data)
    {
        super.onActivityResult(requestCode, resultCode, data);

        boolean secureConnection = false;

        switch (requestCode)
        {
            // device is connected
            case REQUEST_CONNECT_DEVICE_SECURE:
                secureConnection = true;
                // no break here ...
            case REQUEST_CONNECT_DEVICE_INSECURE:
                // When BtDeviceListActivity returns with a device to connect
                if (resultCode == Activity.RESULT_OK)
                {
                    // Get the device MAC address
                    String address = Objects.requireNonNull(data.getExtras()).getString(
                            BtDeviceListActivity.EXTRA_DEVICE_ADDRESS);
                    // save reported address as last setting
                    prefs.edit().putString(PRESELECT.LAST_DEV_ADDRESS.toString(), address).apply();
                    switch(CommService.medium)
                    {
                        case BLE:
                            connectBleDevice(address, secureConnection);
                            break;

                        case BLUETOOTH:
                        default:
                            connectBtDevice(address, secureConnection);
                            break;
                    }
                } else
                {
                    setMode(MODE.OFFLINE);
                }
                break;

            // USB device selected
            case REQUEST_CONNECT_DEVICE_USB:
                // DeviceListActivity returns with a device to connect
                if (resultCode == Activity.RESULT_OK)
                {
                    mCommService = new UsbCommService(this, mHandler);
                    mCommService.connect(UsbDeviceListActivity.selectedPort, true);
                } else
                {
                    setMode(MODE.OFFLINE);
                }
                break;

            // bluetooth enabled
            case REQUEST_ENABLE_BT:
                // When the request to enable Bluetooth returns
                if (resultCode == Activity.RESULT_OK)
                {
                    // Start online mode
                    setMode(MODE.ONLINE);
                } else
                {
                    // Set offline mode
                    setMode(MODE.OFFLINE);
                }
                break;

            // file selected
            case REQUEST_SELECT_FILE:
                if (resultCode == RESULT_OK)
                {
                    // Get the Uri of the selected file
                    Uri uri = data.getData();
                    loadDataFromUri(uri);
                }
                break;

            // settings finished
            case REQUEST_SETTINGS:
            {
                // change handling done by callbacks
            }
            break;

            // graphical data view finished
            case REQUEST_GRAPH_DISPLAY_DONE:
                // let context know that we are in list mode again ...
                dataViewMode = DATA_VIEW_MODE.LIST;
                break;
        }
    }

    void loadDataFromUri(Uri uri) {
        log.info("Load content: " + uri);
        // load data ...
        fileHelper.loadDataThreaded(uri, mHandler);
        // don't allow saving it again
        setMenuItemEnable(R.id.save, false);
        setMenuItemEnable(R.id.obd_services, true);
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences prefs, String key)
    {
        // keep main display on?
        if (key == null || KEEP_SCREEN_ON.equals(key))
        {
            getWindow().addFlags(prefs.getBoolean(KEEP_SCREEN_ON, true)
                    ? WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                    : 0);
        }

        // FULL SCREEN operation based on preference settings
        if (key == null || PREF_FULLSCREEN.equals(key))
        {
            getWindow().setFlags(prefs.getBoolean(PREF_FULLSCREEN, true)
                            ? WindowManager.LayoutParams.FLAG_FULLSCREEN : 0,
                    WindowManager.LayoutParams.FLAG_FULLSCREEN);
        }

        // theme (day/night) mode
        if (key == null || THEME_MODE.equals(key))
        {
            applyThemeMode(true);
        }

        // set default comm medium
        if (key == null || SettingsActivity.KEY_COMM_MEDIUM.equals(key))
        {
            CommService.medium =
                    CommService.MEDIUM.values()[
                            getPrefsInt(SettingsActivity.KEY_COMM_MEDIUM,
                                    CommService.MEDIUM.BLUETOOTH.ordinal())];
        }

        // enable/disable ELM adaptive timing
        if (key == null || ELM_ADAPTIVE_TIMING.equals(key))
        {
            CommService.elm.mAdaptiveTiming.setMode(
                    ElmProt.AdaptTimingMode.valueOf(
                            prefs.getString(ELM_ADAPTIVE_TIMING,
                                    ElmProt.AdaptTimingMode.OFF.toString())));
        }

        // set protocol flag to initiate immediate reset on NRC reception
        if (key == null || ELM_RESET_ON_NRC.equals(key))
        {
            CommService.elm.setResetOnNrc(prefs.getBoolean(ELM_RESET_ON_NRC, false));
        }

        // set custom ELM init commands
        if (key == null || ELM_CUSTOM_INIT_CMDS.equals(key))
        {
            String value = prefs.getString(ELM_CUSTOM_INIT_CMDS, null);
            if (value != null && value.length() > 0)
            {
                CommService.elm.setCustomInitCommands(value.split("\n"));
            }
        }

        // ELM timeout
        if (key == null || SettingsActivity.ELM_MIN_TIMEOUT.equals(key))
        {
            CommService.elm.mAdaptiveTiming.setElmTimeoutMin(
                    getPrefsInt(SettingsActivity.ELM_MIN_TIMEOUT,
                            CommService.elm.mAdaptiveTiming.getElmTimeoutMin()));
        }

        // ... measurement system
        if (key == null || MEASURE_SYSTEM.equals(key))
        {
            setConversionSystem(getPrefsInt(MEASURE_SYSTEM, EcuDataItem.SYSTEM_METRIC));
        }

        // ... preferred protocol
        if (key == null || SettingsActivity.KEY_PROT_SELECT.equals(key))
        {
            ElmProt.setPreferredProtocol(getPrefsInt(SettingsActivity.KEY_PROT_SELECT, 0));
        }

        // log levels
        if (key == null || LOG_MASTER.equals(key))
        {
            setLogLevels();
        }

        // update from protocol extensions
        if (key == null || key.startsWith("ext_file-"))
        {
            loadPreferredExtensions();
        }

        // set disabled ELM commands
        if (key == null || SettingsActivity.ELM_CMD_DISABLE.equals(key))
        {
            ElmProt.disableCommands(prefs.getStringSet(SettingsActivity.ELM_CMD_DISABLE, null));
        }

        // AutoHide ToolBar
        if (key == null || PREF_AUTOHIDE.equals(key) || PREF_AUTOHIDE_DELAY.equals(key))
        {
            setAutoHider(prefs.getBoolean(PREF_AUTOHIDE, false));
        }

        // Max. data disabling debounce counter
        if (key == null || PREF_DATA_DISABLE_MAX.equals(key))
        {
            EcuDataItem.MAX_ERROR_COUNT = getPrefsInt(PREF_DATA_DISABLE_MAX, 3);
        }

        // Customized PID display color preference
        if (key != null)
        {
            // specific key -> update single
            updatePidColor(key);
            updatePidDisplayRange(key);
            updatePidUpdatePeriod(key);
        }
        else
        {
            // loop through all keys
            for (String currKey : prefs.getAll().keySet())
            {
                // update by key
                updatePidColor(currKey);
                updatePidDisplayRange(currKey);
                updatePidUpdatePeriod(currKey);
            }
        }
    }

    /**
     * Update PID PV display color from preference
     * @param key Preference key
     */
    private void updatePidColor(String key)
    {
        int pos = key.indexOf("/".concat(EcuDataPv.FID_COLOR));
        if(pos >= 0)
        {
            String mnemonic = key.substring(0, pos);
            EcuDataItem itm = EcuDataItems.byMnemonic.get(mnemonic);
            // Default BLACK is to detect key removal
            Integer color = prefs.getInt(key, Color.BLACK);
            if(Color.BLACK != color)
            {
                itm.pv.put(EcuDataPv.FID_COLOR, color);
                log.info(String.format("PID pref %s=#%08x", key, color));
            }
        }
    }

    /**
     * Update PID PV display color from preference
     * @param key Preference key
     */
    private void updatePidDisplayRange(String key)
    {
        final String[] rangeFields = new String[]
        {
            EcuDataPv.FID_MIN,
            EcuDataPv.FID_MAX
        };
        // Loop through <MIN/MAX>> fields
        for (String field : rangeFields)
        {
            // If preference key matches PID/<MIN/MAX>
            int pos = key.indexOf("/".concat(field));
            if (pos >= 0)
            {
                // Default MAX_VALUE is to detect key removal
                Number value = prefs.getFloat(key, Float.MAX_VALUE);
                if (Float.MAX_VALUE != value.floatValue())
                {
                    // Find corresponding data item
                    String mnemonic = key.substring(0, pos);
                    EcuDataItem itm = EcuDataItems.byMnemonic.get(mnemonic);
                    // update display range limit in data item
                    itm.pv.put(field, value);

                    log.info(String.format("PID pref %s=%f", key, value));
                }
            }
        }
    }

    /**
     * Update customized PID display update period from preference
     * @param key Preference key
     */
    private void updatePidUpdatePeriod(String key)
    {
            // If preference key matches PID/<MIN/MAX>
            int pos = key.indexOf("/".concat(EcuDataPv.FID_UPDT_PERIOD));
            if (pos >= 0)
            {
                // Default MAX_VALUE is to detect key removal
                long value = prefs.getLong(key, 0);
                if (0 != value)
                {
                    // Find corresponding data item
                    String mnemonic = key.substring(0, pos);
                    EcuDataItem itm = EcuDataItems.byMnemonic.get(mnemonic);
                    // update display range limit in data item
                    itm.updatePeriod_ms = value;

                    log.info(String.format("PID pref %s=%d", key, value));
                }
            }
    }

    /**
     * Handle long licks on OBD data list items
     */
    @Override
    public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id)
    {
        Intent intent;
        EcuDataPv pv;

        switch (CommService.elm.getService())
        {
            /* if we are in OBD data mode:
             * ->Long click on an item starts the single item dashboard activity
             */
            case ObdProt.OBD_SVC_DATA:
                pv = (EcuDataPv) getListAdapter().getItem(position);
                /* only numeric values may be shown as graph/dashboard */
                if (pv.get(EcuDataPv.FID_VALUE) instanceof Number)
                {
                    DashBoardActivity.setAdapter(getListAdapter());
                    intent = new Intent(this, DashBoardActivity.class);
                    intent.putExtra(DashBoardActivity.POSITIONS, new int[]{position});
                    startActivity(intent);
                }
                break;

            /* If we are in DFC mode of any kind
             * -> Long click leads to a web search for selected DFC
             */
            case ObdProt.OBD_SVC_READ_CODES:
            case ObdProt.OBD_SVC_PERMACODES:
            case ObdProt.OBD_SVC_PENDINGCODES:
                try
                {
                    intent = new Intent(Intent.ACTION_WEB_SEARCH);
                    EcuCodeItem dfc = (EcuCodeItem) getListAdapter().getItem(position);
                    intent.putExtra(SearchManager.QUERY,
                            "OBD " + String.valueOf(dfc.get(EcuCodeItem.FID_CODE)));
                    startActivity(intent);
                } catch (Exception e)
                {
                    log.log(Level.SEVERE, "WebSearch DFC", e);
                    Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                }
                break;

            case ObdProt.OBD_SVC_VEH_INFO:
                // copy VID content to clipboard ...
                pv = (EcuDataPv) getListAdapter().getItem(position);
                ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                ClipData clip = ClipData.newPlainText(String.valueOf(pv.get(EcuDataPv.FID_DESCRIPT)),
                        String.valueOf(pv.get(EcuDataPv.FID_VALUE)));
                clipboard.setPrimaryClip(clip);
                // Show Toast message
                Toast.makeText(this, R.string.copied_to_clipboard, Toast.LENGTH_SHORT).show();
                break;

            case ObdProt.OBD_SVC_CTRL_MODE:
                pv = (EcuDataPv) getListAdapter().getItem(position);
                // Confirm & perform OBD test control ...
                confirmObdTestControl(pv.get(EcuDataPv.FID_DESCRIPT).toString(),
                        ObdProt.OBD_SVC_CTRL_MODE,
                        pv.getAsInt(EcuDataPv.FID_PID));
                break;
        }
        return true;
    }

    /**
     * Handler for PV change events This handler just forwards the PV change
     * events to the android handler, since all adapter / GUI actions have to be
     * performed from the main handler
     *
     * @param event PvChangeEvent which is reported
     */
    @Override
    public synchronized void pvChanged(PvChangeEvent event)
    {
        // forward PV change to the UI Activity
        Message msg = mHandler.obtainMessage(MainActivity.MESSAGE_DATA_ITEMS_CHANGED);
        if (!event.isChildEvent())
        {
            msg.obj = event;
            mHandler.sendMessage(msg);
        }
    }

    /**
     * Check if restore of specified preselection is wanted from settings
     *
     * @param preselect specified preselect
     * @return flag if preselection shall be restored
     */
    private boolean istRestoreWanted(PRESELECT preselect)
    {
        return prefs.getStringSet(PREF_USE_LAST, emptyStringSet).contains(preselect.toString());
    }

    /**
     * Check if last data selection shall be restored
     * <p>
     * If previously selected items shall be re-selected, then re-select them
     */
    private void checkToRestoreLastDataSelection()
    {
        // if last data items shall be restored
        if (istRestoreWanted(PRESELECT.LAST_ITEMS))
        {
            // get preference for last seleted items
            int[] lastSelectedItems =
                    toIntArray(prefs.getString(PRESELECT.LAST_ITEMS.toString(), ""));
            // select last selected items
            if (lastSelectedItems.length > 0)
            {
                if (!selectDataItems(lastSelectedItems))
                {
                    // if items could not be applied
                    // remove invalid preselection
                    prefs.edit().remove(PRESELECT.LAST_ITEMS.toString()).apply();
                    log.warning(String.format("Invalid preselection: %s",
                            Arrays.toString(lastSelectedItems)));
                }
            }
        }
    }

    /**
     * Check if last view mode shall be restored
     * <p>
     * If last view mode shall be restored by user settings,
     * then restore the last selected view mode
     */
    private void checkToRestoreLastViewMode()
    {
        // if last view mode shall be restored
        if (istRestoreWanted(PRESELECT.LAST_VIEW_MODE))
        {
            // set last data view mode
            DATA_VIEW_MODE lastMode =
                    DATA_VIEW_MODE.valueOf(prefs.getString(PRESELECT.LAST_VIEW_MODE.toString(),
                            DATA_VIEW_MODE.LIST.toString()));
            setDataViewMode(lastMode);
        }
    }

    /**
     * convert result of Arrays.toString(int[]) back into int[]
     *
     * @param input String of array
     * @return int[] of String value
     */
    private int[] toIntArray(String input)
    {
        int[] result = {};
        int numValidEntries = 0;
        try
        {
            String beforeSplit = input.replaceAll("\\[|]|\\s", "");
            String[] split = beforeSplit.split(",");
            int[] ints = new int[split.length];
            for (String s : split)
            {
                if (s.length() > 0)
                {
                    ints[numValidEntries++] = Integer.parseInt(s);
                }
            }
            result = Arrays.copyOf(ints, numValidEntries);
        } catch (Exception ex)
        {
            log.severe(ex.toString());
        }

        return result;
    }

    /**
     * Return a human-readable protocol description for well-known ECU addresses,
     * or an empty string if the address is not recognised.
     */
    private static String describeEcuAddress(int addr)
    {
        switch (addr)
        {
            case 0x7E8:      return "ECM (11-bit CAN)";
            case 0x7E9:      return "TCM (11-bit CAN)";
            case 0x7EA:      return "SCM (11-bit CAN)";
            case 0x18DAF110: return "ECM (29-bit CAN)";
            case 0x18DAF121: return "TCM (29-bit CAN)";
            case 0x10:       return "ECM (KW2000/ISO9141)";
            case 0x12:       return "TCM (KW2000/ISO9141)";
            default:         return "";
        }
    }

    /**
     * Prompt for selection of a single ECU from list of available ECUs
     *
     * @param ecuAdresses List of available ECUs
     */
    private void selectEcu(final Set<Integer> ecuAdresses)
    {
        // if more than one ECUs available ...
        if (ecuAdresses.size() > 1)
        {
            int preferredAddress = prefs.getInt(PRESELECT.LAST_ECU_ADDRESS.toString(), 0);
            // check if last preferred address matches any of the reported addresses
            if (istRestoreWanted(PRESELECT.LAST_ECU_ADDRESS)
                    && ecuAdresses.contains(preferredAddress))
            {
                // set address
                CommService.elm.setEcuAddress(preferredAddress);
            } else
            {
                // NO match with preference -> allow selection

                // .. allow selection of single ECU address ...
                final Integer[] addrArray = ecuAdresses.toArray(new Integer[0]);
                final CharSequence[] entries = new CharSequence[addrArray.length];
                for (int i = 0; i < addrArray.length; i++)
                {
                    String desc = describeEcuAddress(addrArray[i]);
                    entries[i] = desc.isEmpty()
                            ? String.format("0x%X", addrArray[i])
                            : String.format("0x%X — %s", addrArray[i], desc);
                }
                // show dialog ...
                dlgBuilder
                        .setTitle(R.string.select_ecu_addr)
                        .setItems(entries, new DialogInterface.OnClickListener()
                        {
                            @Override
                            public void onClick(DialogInterface dialog, int which)
                            {
                                int address = addrArray[which];
                                // set address
                                CommService.elm.setEcuAddress(address);
                                // set this as preference (preference change will trigger ELM command)
                                prefs.edit().putInt(PRESELECT.LAST_ECU_ADDRESS.toString(), address)
                                        .apply();
                            }
                        })
                        .show();
            }
        }
    }

    /**
     * OnClick handler - Browse URL from content description
     *
     * @param view view source of click event
     */
    public void browseClickedUrl(View view)
    {
        String url = view.getContentDescription().toString();
        startActivity(new Intent(Intent.ACTION_VIEW).setData(Uri.parse(url)));
    }

    /**
     * Unhide action bar
     */
    private void unHideActionBar()
    {
        if (toolbarAutoHider != null)
        {
            toolbarAutoHider.showComponent();
        }
    }

    /**
     * Read the tri-state theme preference, migrating the old boolean night_mode
     * preference on first read for users upgrading from an earlier version.
     */
    static String getThemeModePref(SharedPreferences prefs)
    {
        if (prefs.contains(THEME_MODE))
        {
            return prefs.getString(THEME_MODE, "system");
        }
        if (prefs.contains(NIGHT_MODE))
        {
            String migrated = prefs.getBoolean(NIGHT_MODE, false) ? "dark" : "light";
            prefs.edit().putString(THEME_MODE, migrated).remove(NIGHT_MODE).apply();
            return migrated;
        }
        return "system";
    }

    static int themeModeToNightMode(String themeMode)
    {
        switch (themeMode)
        {
            case "dark":
                return AppCompatDelegate.MODE_NIGHT_YES;
            case "light":
                return AppCompatDelegate.MODE_NIGHT_NO;
            default:
                return AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        }
    }

    /**
     * Apply the tri-state theme preference application-wide via AppCompatDelegate.
     * PluginManager (MainActivity's superclass) migrated to AppCompatActivity in
     * AndrOBD-libplugin#36, so AppCompatDelegate's override reaches MainActivity
     * correctly like any other activity here; this explicit recreate() is just a
     * belt-and-braces trigger for a live preference change, not a workaround for
     * a missing AppCompatActivity base.
     */
    private void applyThemeMode(boolean recreateIfChanged)
    {
        int wanted = themeModeToNightMode(getThemeModePref(prefs));
        boolean changed = AppCompatDelegate.getDefaultNightMode() != wanted;
        AppCompatDelegate.setDefaultNightMode(wanted);
        if (changed && recreateIfChanged)
        {
            recreate();
        }
    }

    private void setNumCodes(int newNumCodes)
    {
        // set list background based on MIL status
        View list = findViewById(R.id.obd_list);
        if (list != null)
        {
            list.setBackgroundResource((newNumCodes & 0x80) != 0
                    ? R.drawable.mil_on
                    : R.drawable.mil_off);
        }
        // enable / disable freeze frames based on number of codes
        setMenuItemEnable(R.id.service_freezeframes, (newNumCodes != 0));
    }

    /**
     * Set enabled state for a specified menu item
     * This includes visual feedback by shading disabled items to clearly
     * indicate their state to users.
     * 
     * Used to dynamically enable/disable menu options based on:
     * - Connection status (enable diagnostic functions when connected)
     * - Data availability (enable freeze frames when fault codes exist)
     * - Application state (enable disconnect when connected)
     *
     * @param id      ID of menu item to modify
     * @param enabled flag if item should be enabled/disabled
     */
    private void setMenuItemEnable(int id, boolean enabled)
    {
        if (menu != null)
        {
            MenuItem item = menu.findItem(id);
            if (item != null)
            {
                item.setEnabled(enabled);

                // if menu item has icon, adjust its visual appearance
                Drawable icon = item.getIcon();
                if (icon != null)
                {
                    // set icon transparency to provide visual feedback
                    icon.setAlpha(enabled ? 255 : 127);
                }
            }
        }
    }

    /**
     * Set visibility state for a specified menu item
     * Used to show/hide menu items based on application context.
     * 
     * Examples:
     * - Show "Connect" when disconnected, hide when connected
     * - Show "Disconnect" when connected, hide when disconnected  
     * - Show diagnostic options only when adapter is connected
     *
     * @param id      ID of menu item to modify
     * @param visible flag if item should be visible/hidden
     */
    private void setMenuItemVisible(int id, boolean visible)
    {
        if (menu != null)
        {
            MenuItem item = menu.findItem(id);
            if (item != null)
            {
                item.setVisible(visible);
            }
        }
    }

    /**
     * Update menu visibility based on current mode
     */
    private void updateMenuVisibility()
    {
        if (menu == null)
        {
            updateConnectButton();
            return;
        }
        
        switch (mode)
        {
            case OFFLINE:
                // In offline mode, show connect button, hide disconnect
                setMenuItemVisible(R.id.secure_connect_scan, false); // connect only via the big button
                setMenuItemVisible(R.id.disconnect, false);
                setMenuItemEnable(R.id.obd_services, false);
                // Ensure other important menu items are visible
                setMenuItemVisible(R.id.settings, true);
                setMenuItemVisible(R.id.day_night_mode, true);
                break;

            case DEMO:
            case ONLINE:
                // In online mode, hide connect button, show disconnect
                setMenuItemVisible(R.id.secure_connect_scan, false);
                setMenuItemVisible(R.id.disconnect, true);
                setMenuItemEnable(R.id.obd_services, true);
                break;

            default:
                // Default visibility for other modes
                break;
        }
        updateConnectButton();
    }

    /**
     * Update the big connect button and the adapter info on the start screen
     */
    private void updateConnectButton()
    {
        boolean connected = (mode == MODE.DEMO) || (mode == MODE.ONLINE && adapterConnected);
        boolean connecting = (mode == MODE.ONLINE && !adapterConnected);

        // CONNECT button only while not connected; it comes back when the connection is lost
        View offline = findViewById(R.id.panel_offline);
        if (offline != null) offline.setVisibility(connected ? View.GONE : View.VISIBLE);
        View online = findViewById(R.id.panel_online);
        if (online != null) online.setVisibility(connected ? View.VISIBLE : View.GONE);

        View btn = findViewById(R.id.btn_connect);
        if (btn instanceof android.widget.Button)
        {
            ((android.widget.Button) btn).setText(connecting
                    ? R.string.jpp_connecting
                    : R.string.jpp_connect);
        }
        View status = findViewById(R.id.txt_conn_status);
        if (status instanceof android.widget.TextView)
        {
            String name = (mode == MODE.DEMO)
                    ? getString(R.string.jpp_adapter_demo)
                    : (mConnectedDeviceName != null ? mConnectedDeviceName : getMediumLabel(CommService.medium));
            String elmState = (lastElmStatusText == null) ? "" : String.valueOf(lastElmStatusText);
            ((android.widget.TextView) status).setText(connected
                    ? getString(R.string.jpp_status_connected, name, elmState)
                    : getString(connecting
                            ? R.string.jpp_status_connecting
                            : R.string.jpp_status_not_connected));
        }
        View info = findViewById(R.id.txt_adapter);
        if (info instanceof android.widget.TextView)
        {
            String device = "";
            if (CommService.medium == CommService.MEDIUM.BLUETOOTH
                    || CommService.medium == CommService.MEDIUM.BLE)
            {
                String address = prefs.getString(PRESELECT.LAST_DEV_ADDRESS.toString(), null);
                if (address != null && !address.isEmpty())
                {
                    device = getString(R.string.jpp_adapter_device, address);
                }
            }
            ((android.widget.TextView) info).setText(
                    getString(R.string.jpp_adapter_info, getMediumLabel(CommService.medium), device));
        }
    }

    /**
     * Get human readable label for a communication medium
     */
    private String getMediumLabel(CommService.MEDIUM medium)
    {
        switch (medium)
        {
            case DEMO: return getString(R.string.jpp_adapter_demo);
            case BLE: return getString(R.string.jpp_adapter_ble);
            case USB: return getString(R.string.jpp_adapter_usb);
            case NETWORK: return getString(R.string.jpp_adapter_wifi);
            case BLUETOOTH:
            default: return getString(R.string.jpp_adapter_bt);
        }
    }

    /** a connect was requested, but permissions / BT enabling are pending */
    private boolean pendingConnect = false;

    /**
     * Handler for the big CONNECT / DISCONNECT button on the start screen
     */
    public void onConnectButtonClicked(View view)
    {
        if (mode == MODE.ONLINE || mode == MODE.DEMO)
        {
            userDisconnect();
            return;
        }
        startConnection();
    }

    /**
     * Disconnect requested by the user (no "connection lost" message)
     */
    private void userDisconnect()
    {
        stopRecordings();
        adapterConnected = false;
        if (mCommService != null)
        {
            mCommService.stop();
        }
        setMode(MODE.OFFLINE);
        if (CommService.elm.getService() != ObdProt.OBD_SVC_NONE)
        {
            setObdService(ObdProt.OBD_SVC_NONE, null);
        }
        updateMenuVisibility();
    }

    /** start screen: settings */
    public void onHomeSettings(View view)
    {
        startActivityForResult(new Intent(this, SettingsActivity.class), REQUEST_SETTINGS);
    }

    /** group of the bottom tab bar: 0=none, 1=Diagnostics, 2=Monitors */
    private int tabGroup = 0;
    /** selected tab inside the tab group */
    private int activeTab = 0;
    /** keep the tab bar on the next setObdService() call */
    private boolean keepTabs = false;

    /** open an OBD service together with the bottom tab bar of a group */
    private void openTabbed(int group, int tab, int service, CharSequence title)
    {
        tabGroup = group;
        activeTab = tab;
        keepTabs = true;
        setObdService(service, title);
    }

    /** start screen: diagnostics (trouble codes, freeze frame, PID values, report) */
    public void onHomeDiagnostics(View view)
    {
        openTabbed(1, 0, ObdProt.OBD_SVC_READ_CODES, getString(R.string.jpp_diagnostics));
    }

    /** start screen: monitors (I/M readiness, O2 sensors, vehicle info) */
    public void onHomeMonitors(View view)
    {
        openTabbed(2, 0, ObdProt.OBD_SVC_DATA, getString(R.string.jpp_monitors));
        applyMonitorFilter();
    }

    /** start screen: logs (graphs, recorded files, adapter messages) */
    public void onHomeLogs(View view)
    {
        // the vehicle has to deliver live data for graphs and recordings
        if (CommService.elm.getService() != ObdProt.OBD_SVC_DATA)
        {
            setObdService(ObdProt.OBD_SVC_DATA, getString(R.string.jpp_logs));
        }
        startActivity(new Intent(this, LogsActivity.class));
    }

    /** start screen: map with live position, routes and parked car */
    public void onHomeMaps(View view)
    {
        startActivity(new Intent(this, MapsActivity.class));
    }

    /** start screen: recorded trips */
    public void onHomeTrips(View view)
    {
        startActivity(new Intent(this, TripsActivity.class));
    }

    private static final int REQUEST_LOCATION = 10;

    /** record the trip while the adapter is connected (needs the GPS permission) */
    private void startTripRecording()
    {
        if (!JppLocation.hasPermission(this) && !prefs.getBoolean("jpp_location_asked", false))
        {
            prefs.edit().putBoolean("jpp_location_asked", true).apply();
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, REQUEST_LOCATION);
        }
        TripRecorder.get().start(this);
    }

    /** end of the connection: close trip and recordings */
    private void stopRecordings()
    {
        TripRecorder.get().stop();
        LogRecorder.get().stop();
    }

    /** monitors tab On-Board: raw results of the on-board monitoring tests (mode 06) */
    private void showOnBoardMonitoring()
    {
        final Mode06Reader reader = new Mode06Reader();
        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.jpp_tab_onboard)
                .setMessage(R.string.jpp_onboard_reading)
                .setNegativeButton(android.R.string.cancel, (d, w) -> reader.cancel())
                .setCancelable(false)
                .create();
        dialog.show();
        reader.run(new Mode06Reader.Callback()
        {
            @Override
            public void onProgress(String message)
            {
                dialog.setMessage(getString(R.string.jpp_onboard_reading) + "\n" + message);
            }

            @Override
            public void onFinished(List<String> lines)
            {
                dialog.dismiss();
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle(R.string.jpp_tab_onboard)
                        .setMessage(lines.isEmpty()
                                ? getString(R.string.jpp_onboard_none)
                                : getString(R.string.jpp_onboard_raw) + "\n\n"
                                + android.text.TextUtils.join("\n", lines))
                        .setPositiveButton(android.R.string.ok, null)
                        .show();
            }
        });
    }

    /** bottom tab selected */
    public void onTabClicked(View v)
    {
        int idx;
        try
        {
            idx = Integer.parseInt(String.valueOf(v.getTag()));
        } catch (NumberFormatException e)
        {
            return;
        }
        if (tabGroup == 1)
        {
            CharSequence title = getString(R.string.jpp_diagnostics);
            switch (idx)
            {
                case 0:
                    openTabbed(1, 0, ObdProt.OBD_SVC_READ_CODES, title);
                    break;
                case 1:
                    openTabbed(1, 1, ObdProt.OBD_SVC_FREEZEFRAME, title);
                    break;
                case 2:
                    openTabbed(1, 2, ObdProt.OBD_SVC_DATA, title);
                    break;
                case 3:
                    activeTab = 3;
                    updateTabBar();
                    showDiagnosticReport();
                    break;
            }
        } else if (tabGroup == 2)
        {
            CharSequence title = getString(R.string.jpp_monitors);
            if (idx == 2)
            {
                openTabbed(2, 2, ObdProt.OBD_SVC_VEH_INFO, title);
            } else if (idx == 0 || idx == 1)
            {
                openTabbed(2, idx, ObdProt.OBD_SVC_DATA, title);
                applyMonitorFilter();
            } else if (idx == 3)
            {
                openTabbed(2, 3, ObdProt.OBD_SVC_DATA, title);
                showOnBoardMonitoring();
            }
        }
    }

    /** sub selector of the trouble code tab: confirmed / pending / permanent / clear */
    public void onSubTabClicked(View v)
    {
        String tag = String.valueOf(v.getTag());
        if ("clear".equals(tag))
        {
            clearObdFaultCodes();
            return;
        }
        try
        {
            openTabbed(1, 0, Integer.parseInt(tag), getString(R.string.jpp_diagnostics));
        } catch (NumberFormatException ignored)
        {
        }
    }

    /** show / hide and highlight the bottom tab bar for the current service */
    private void updateTabBar()
    {
        View bar = findViewById(R.id.tab_bar);
        View sub = findViewById(R.id.sub_bar);
        if (bar == null || sub == null) return;

        bar.setVisibility(tabGroup != 0 ? View.VISIBLE : View.GONE);
        boolean codes = tabGroup == 1
                && (obdService == ObdProt.OBD_SVC_READ_CODES
                || obdService == ObdProt.OBD_SVC_PENDINGCODES
                || obdService == ObdProt.OBD_SVC_PERMACODES);
        sub.setVisibility(codes ? View.VISIBLE : View.GONE);
        if (tabGroup == 0) return;

        final int[] labels = (tabGroup == 1)
                ? new int[]{R.string.jpp_tab_codes, R.string.jpp_tab_freeze,
                R.string.jpp_tab_pids, R.string.jpp_tab_report}
                : new int[]{R.string.jpp_tab_readiness, R.string.jpp_tab_o2,
                R.string.jpp_tab_vehicle, R.string.jpp_tab_onboard};
        final int[] ids = {R.id.tab0, R.id.tab1, R.id.tab2, R.id.tab3};
        for (int i = 0; i < ids.length; i++)
        {
            View t = findViewById(ids[i]);
            if (!(t instanceof android.widget.TextView)) continue;
            if (labels[i] == 0)
            {
                t.setVisibility(View.GONE);
                continue;
            }
            t.setVisibility(View.VISIBLE);
            ((android.widget.TextView) t).setText(labels[i]);
            ((android.widget.TextView) t).setTextColor(i == activeTab ? 0xFF4FA3FF : 0xFFBDBDBD);
        }
        final int[] subIds = {R.id.sub0, R.id.sub1, R.id.sub2};
        final int[] subServices = {ObdProt.OBD_SVC_READ_CODES, ObdProt.OBD_SVC_PENDINGCODES,
                ObdProt.OBD_SVC_PERMACODES};
        for (int i = 0; i < subIds.length; i++)
        {
            View t = findViewById(subIds[i]);
            if (t instanceof android.widget.TextView)
            {
                ((android.widget.TextView) t).setTextColor(
                        obdService == subServices[i] ? 0xFF4FA3FF : 0xFFBDBDBD);
            }
        }
    }

    /** is the PID part of the selected monitor tab? */
    private static boolean isMonitorPid(int tab, int pid)
    {
        if (tab == 0)
        {
            return pid == 0x01 || pid == 0x03 || pid == 0x12 || pid == 0x41;
        }
        return (pid >= 0x13 && pid <= 0x1F)
                || (pid >= 0x24 && pid <= 0x2B)
                || (pid >= 0x34 && pid <= 0x3B);
    }

    /** limit the data list to the PIDs of the selected monitor tab */
    private void applyMonitorFilter()
    {
        applyMonitorFilterNow();
        // the vehicle's PID list may arrive a bit later
        new Handler(android.os.Looper.getMainLooper()).postDelayed(this::applyMonitorFilterNow, 2500);
    }

    private void applyMonitorFilterNow()
    {
        if (tabGroup != 2 || obdService != ObdProt.OBD_SVC_DATA
                || currDataAdapter != mPidAdapter || activeTab > 1) return;
        ArrayList<Integer> positions = new ArrayList<>();
        TreeSet<Integer> pids = new TreeSet<>();
        for (int i = 0; i < currDataAdapter.getCount(); i++)
        {
            Object item = currDataAdapter.getItem(i);
            if (!(item instanceof EcuDataPv)) continue;
            int pid = ((EcuDataPv) item).getAsInt(EcuDataPv.FID_PID);
            if (isMonitorPid(activeTab, pid))
            {
                positions.add(i);
                pids.add(pid);
            }
        }
        if (positions.isEmpty()) return;
        int[] pos = new int[positions.size()];
        for (int i = 0; i < pos.length; i++) pos[i] = positions.get(i);
        currDataAdapter.filterPositions(pos);
        setFixedPids(pids);
    }

    /** is any of the vehicle's measurements in this PID range? */
    private boolean anyPid(int from, int to)
    {
        for (Object o : ObdProt.PidPvs.values())
        {
            if (o instanceof EcuDataPv)
            {
                int pid = ((EcuDataPv) o).getAsInt(EcuDataPv.FID_PID);
                if (pid >= from && pid <= to) return true;
            }
        }
        return false;
    }

    /** report tab: what the vehicle delivers; every entry opens its screen */
    private void showDiagnosticReport()
    {
        final String ok = "\u2713  ";
        final String bad = "\u2717  ";
        boolean readiness = anyPid(0x01, 0x01);
        boolean o2 = anyPid(0x13, 0x1F) || anyPid(0x24, 0x2B) || anyPid(0x34, 0x3B);
        boolean vehicle = ObdProt.VidPvs.size() > 0;
        boolean data = ObdProt.PidPvs.size() > 0;
        final String[] entries = {
                (readiness ? ok : bad) + getString(R.string.jpp_tab_readiness),
                ok + getString(R.string.jpp_report_codes, CommService.elm.getNumCodes()),
                (data ? ok : bad) + getString(R.string.jpp_tab_freeze),
                (o2 ? ok : bad) + getString(R.string.jpp_tab_o2),
                "\u25B6  " + getString(R.string.jpp_tab_onboard),
                (vehicle ? ok : bad) + getString(R.string.jpp_tab_vehicle)};
        final CharSequence monitors = getString(R.string.jpp_monitors);
        final CharSequence diagnostics = getString(R.string.jpp_diagnostics);
        new AlertDialog.Builder(this)
                .setTitle(R.string.jpp_report_title)
                .setItems(entries, (d, which) ->
                {
                    switch (which)
                    {
                        case 0:
                            openTabbed(2, 0, ObdProt.OBD_SVC_DATA, monitors);
                            applyMonitorFilter();
                            break;
                        case 1:
                            openTabbed(1, 0, ObdProt.OBD_SVC_READ_CODES, diagnostics);
                            break;
                        case 2:
                            openTabbed(1, 1, ObdProt.OBD_SVC_FREEZEFRAME, diagnostics);
                            break;
                        case 3:
                            openTabbed(2, 1, ObdProt.OBD_SVC_DATA, monitors);
                            applyMonitorFilter();
                            break;
                        case 4:
                            openTabbed(2, 3, ObdProt.OBD_SVC_DATA, monitors);
                            showOnBoardMonitoring();
                            break;
                        default:
                            openTabbed(2, 2, ObdProt.OBD_SVC_VEH_INFO, monitors);
                            break;
                    }
                })
                .setNeutralButton(R.string.jpp_report_share, (d, w) ->
                {
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType("text/plain");
                    send.putExtra(Intent.EXTRA_SUBJECT, getString(R.string.jpp_report_title));
                    send.putExtra(Intent.EXTRA_TEXT, android.text.TextUtils.join("\n", entries));
                    startActivity(Intent.createChooser(send, getString(R.string.jpp_report_title)));
                })
                .setPositiveButton(R.string.jpp_close, null)
                .show();
    }

    /** start screen: live data list */
    public void onHomeLiveData(View view)
    {
        setObdService(ObdProt.OBD_SVC_DATA, getString(R.string.jpp_live_data));
    }

    /** start screen: read fault codes */
    public void onHomeReadCodes(View view)
    {
        setObdService(ObdProt.OBD_SVC_READ_CODES, getString(R.string.jpp_read_codes));
    }

    /** start screen: clear fault codes (with confirmation) */
    public void onHomeClearCodes(View view)
    {
        // same as the menu: confirmation dialog, then show the (re-read) fault code list
        clearObdFaultCodes();
        setObdService(ObdProt.OBD_SVC_READ_CODES, getString(R.string.jpp_read_codes));
    }

    /** start screen: vehicle information (VIN, calibration) */
    public void onHomeVehicleInfo(View view)
    {
        setObdService(ObdProt.OBD_SVC_VEH_INFO, getString(R.string.jpp_vehicle_info));
    }

    /** preference key for the user's dashboard gauges (comma separated mnemonics) */
    static final String PREF_JPP_DASHBOARD = "jpp_dashboard_items";
    /** default dashboard: speed, rpm, coolant temperature, short / long term fuel trim */
    static final String DEFAULT_JPP_DASHBOARD =
            "vehicle_speed,engine_speed,engine_coolant_temperature,fuel_trim_short_b1,fuel_trim_long_b1";

    /** get the user's dashboard gauges in display order */
    private ArrayList<String> getDashboardItems()
    {
        ArrayList<String> result = new ArrayList<>();
        String value = prefs.getString(PREF_JPP_DASHBOARD, DEFAULT_JPP_DASHBOARD);
        for (String mnemonic : value.split(","))
        {
            String m = mnemonic.trim();
            if (!m.isEmpty() && EcuDataItems.byMnemonic.containsKey(m) && !result.contains(m))
            {
                result.add(m);
            }
        }
        return result;
    }

    /** start screen: open the user's dashboard */
    public void onHomeDashboard(View view)
    {
        ArrayList<String> items = getDashboardItems();
        if (items.isEmpty())
        {
            Toast.makeText(this, R.string.jpp_dashboard_empty, Toast.LENGTH_LONG).show();
            onHomeCustomizeDashboard(view);
            return;
        }
        // dashboard needs live data to be requested from the vehicle
        if (CommService.elm.getService() != ObdProt.OBD_SVC_DATA)
        {
            setObdService(ObdProt.OBD_SVC_DATA, getString(R.string.jpp_live_data));
        }
        Intent intent = new Intent(this, DashBoardActivity.class);
        intent.putExtra(DashBoardActivity.MNEMONICS, items.toArray(new String[0]));
        intent.putExtra(DashBoardActivity.RES_ID, R.layout.dashboard);
        startActivity(intent);
    }

    /** start screen: choose the gauges of the dashboard */
    public void onHomeCustomizeDashboard(View view)
    {
        DashboardEditor.show(this, null);
    }

    /**
     * Start a connection to the configured adapter.
     * Like professional OBD apps: check permissions, switch on bluetooth,
     * re-use the last adapter or let the user pick one.
     */
    @SuppressLint("MissingPermission")
    private void startConnection()
    {
        if (CommService.medium == CommService.MEDIUM.BLUETOOTH
                || CommService.medium == CommService.MEDIUM.BLE)
        {
            if (mBluetoothAdapter == null)
            {
                mBluetoothAdapter = BluetoothAdapter.getDefaultAdapter();
            }
            if (mBluetoothAdapter == null)
            {
                Toast.makeText(this, R.string.jpp_bt_not_available, Toast.LENGTH_LONG).show();
                return;
            }

            ArrayList<String> missing = new ArrayList<>();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            {
                if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED)
                    missing.add(Manifest.permission.BLUETOOTH_SCAN);
                if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
                    missing.add(Manifest.permission.BLUETOOTH_CONNECT);
            } else
            {
                if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
                    missing.add(Manifest.permission.ACCESS_FINE_LOCATION);
            }
            if (!missing.isEmpty())
            {
                pendingConnect = true;
                ActivityCompat.requestPermissions(this, missing.toArray(new String[0]), REQUEST_BT_PERMISSIONS);
                return;
            }

            if (!mBluetoothAdapter.isEnabled())
            {
                pendingConnect = true;
                startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), REQUEST_ENABLE_BT);
                return;
            }
        }
        pendingConnect = false;
        setMode(MODE.ONLINE);
    }

    /**
     * Handler for the adapter selection text on the start screen
     */
    public void onAdapterTypeClicked(View view)
    {
        final CommService.MEDIUM[] media = {
                CommService.MEDIUM.BLUETOOTH,
                CommService.MEDIUM.BLE,
                CommService.MEDIUM.NETWORK,
                CommService.MEDIUM.USB,
                CommService.MEDIUM.DEMO
        };
        final String[] labels = new String[media.length + 1];
        int checked = 0;
        for (int i = 0; i < media.length; i++)
        {
            labels[i] = getMediumLabel(media[i]);
            if (media[i] == CommService.medium) checked = i;
        }
        labels[media.length] = getString(R.string.jpp_search_other);

        new AlertDialog.Builder(this)
                .setTitle(R.string.jpp_select_adapter)
                .setSingleChoiceItems(labels, checked, (dialog, which) ->
                {
                    dialog.dismiss();
                    // forget remembered device in any case, a new one will be selected
                    SharedPreferences.Editor ed = prefs.edit();
                    ed.remove(PRESELECT.LAST_DEV_ADDRESS.toString());
                    if (which < media.length)
                    {
                        ed.putString(SettingsActivity.KEY_COMM_MEDIUM,
                                String.valueOf(media[which].ordinal()));
                        CommService.medium = media[which];
                    }
                    ed.apply();
                    updateConnectButton();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /**
     * start/stop the autmatic toolbar hider
     */
    private void setAutoHider(boolean active)
    {
        // disable existing hider
        if (toolbarAutoHider != null)
        {
            // cancel auto hider
            toolbarAutoHider.cancel();
            // forget about it
            toolbarAutoHider = null;
        }

        // if new hider shall be activated
        if (active)
        {
            int timeout = getPrefsInt(MainActivity.PREF_AUTOHIDE_DELAY, 15);
            toolbarAutoHider = new AutoHider(this,
                    mHandler,
                    timeout * 1000);
            // start with update resolution of 1 second
            toolbarAutoHider.start(1000);
        }
    }

    /**
     * Get preference int value
     *
     * @param key          preference key name
     * @param defaultValue numeric default value
     * @return preference int value
     */
    @SuppressLint("DefaultLocale")
    private int getPrefsInt(String key, int defaultValue)
    {
        int result = defaultValue;

        try
        {
            result = Integer.valueOf(prefs.getString(key, String.valueOf(defaultValue)));
        } catch (Exception ex)
        {
            // log error message
            log.severe(String.format("Preference '%s'(%d): %s", key, result, ex.toString()));
        }

        return result;
    }

    /**
     * set listeners for data structure changes
     */
    private void setDataListeners()
    {
        // add pv change listeners to trigger model updates
        ObdProt.PidPvs.addPvChangeListener(this,
                PvChangeEvent.PV_ADDED
                        | PvChangeEvent.PV_CLEARED
        );
        ObdProt.VidPvs.addPvChangeListener(this,
                PvChangeEvent.PV_ADDED
                        | PvChangeEvent.PV_CLEARED
        );
        ObdProt.tCodes.addPvChangeListener(this,
                PvChangeEvent.PV_ADDED
                        | PvChangeEvent.PV_CLEARED
        );
        mPluginPvs.addPvChangeListener(this,
                PvChangeEvent.PV_ADDED
                        | PvChangeEvent.PV_CLEARED
        );
    }

    /**
     * set listeners for data structure changes
     */
    private void removeDataListeners()
    {
        // remove pv change listeners
        ObdProt.PidPvs.removePvChangeListener(this);
        ObdProt.VidPvs.removePvChangeListener(this);
        ObdProt.tCodes.removePvChangeListener(this);
        mPluginPvs.removePvChangeListener(this);
    }

    /**
     * get current operating mode
     */
    private MODE getMode()
    {
        return mode;
    }

    /**
     * set new operating mode
     *
     * @param mode new mode
     */
    private void setMode(MODE mode)
    {
        // if this is a mode change, or file reload ...
        if (mode != this.mode || mode == MODE.FILE)
        {
            if (mode != MODE.DEMO)
            {
                stopDemoService();
            }

            // Disable data updates in FILE mode
            ObdItemAdapter.allowDataUpdates = (mode != MODE.FILE);

            switch (mode)
            {
                case OFFLINE:
                    adapterConnected = false;
                    // Mode handled by updateMenuVisibility()
                    break;

                case ONLINE:
                    switch (CommService.medium)
                    {
                        case DEMO:
                            startDemoService();
                            break;

                        case BLUETOOTH:
                            if (mBluetoothAdapter == null || !mBluetoothAdapter.isEnabled())
                            {
                                Toast.makeText(this, getString(R.string.none_found), Toast.LENGTH_SHORT).show();
                                mode = MODE.OFFLINE;
                            } else
                            {
                                // if pre-settings shall be used ...
                                String address = prefs.getString(PRESELECT.LAST_DEV_ADDRESS.toString(), null);
                                if (address != null && !address.isEmpty())
                                {
                                    // ... connect with previously connected device
                                    connectBtDevice(address, prefs.getBoolean("bt_secure_connection", false));
                                } else
                                {
                                    // ... otherwise launch the BtDeviceListActivity to see devices and do scan
                                    Intent serverIntent = new Intent(this, BtDeviceListActivity.class);
                                    startActivityForResult(serverIntent,
                                            prefs.getBoolean("bt_secure_connection", false)
                                                    ? REQUEST_CONNECT_DEVICE_SECURE
                                                    : REQUEST_CONNECT_DEVICE_INSECURE);
                                }
                            }
                            break;

                        case BLE:
                            if (mBluetoothAdapter == null || !mBluetoothAdapter.isEnabled())
                            {
                                Toast.makeText(this, getString(R.string.none_found), Toast.LENGTH_SHORT).show();
                                mode = MODE.OFFLINE;
                            } else
                            {
                                // if pre-settings shall be used ...
                                String address = prefs.getString(PRESELECT.LAST_DEV_ADDRESS.toString(), null);
                                if (address != null && !address.isEmpty())
                                {
                                    // ... connect with previously connected device
                                    connectBleDevice(address, prefs.getBoolean("bt_secure_connection", false));
                                } else
                                {
                                    // ... otherwise launch the BtDeviceListActivity to see devices and do scan
                                    Intent serverIntent = new Intent(this, BleDeviceListActivity.class);
                                    startActivityForResult(serverIntent,
                                            prefs.getBoolean("bt_secure_connection", false)
                                                    ? REQUEST_CONNECT_DEVICE_SECURE
                                                    : REQUEST_CONNECT_DEVICE_INSECURE);
                                }
                            }
                            break;

                        case USB:
                            Intent enableIntent = new Intent(this, UsbDeviceListActivity.class);
                            startActivityForResult(enableIntent, REQUEST_CONNECT_DEVICE_USB);
                            break;

                        case NETWORK:
                            connectNetworkDevice(prefs.getString(DEVICE_ADDRESS, null),
                                    getPrefsInt(DEVICE_PORT, 23));
                            break;
                    }
                    break;

                case DEMO:
                    startDemoService();
                    break;

                case FILE:
                    setStatus(R.string.saved_data);
                    break;

            }
            // remember previous mode
            // set new mode
            this.mode = mode;
            setStatus(mode.toString());

            // Update menu visibility after mode change
            updateMenuVisibility();
        }
    }

    /**
     * set mesaurement conversion system to metric/imperial
     *
     * @param cnvId ID for metric/imperial conversion
     */
    private void setConversionSystem(int cnvId)
    {
        log.info("Conversion: " + getResources().getStringArray(R.array.measure_options)[cnvId]);
        if (EcuDataItem.cnvSystem != cnvId)
        {
            // set coversion system
            EcuDataItem.cnvSystem = cnvId;
        }
    }

    /**
     * Set up loggers
     */
    private void setupLoggers()
    {
        // Apply level first; if logging is OFF, skip creating the log directory and file.
        setLogLevels();
        if (Level.OFF.equals(rootLogger.getLevel())) return;

        // set file handler for log file output
        String logFileName = FileHelper.getPath(this).concat(File.separator).concat("log");
        try
        {
            // ensure log directory is available
            //noinspection ResultOfMethodCallIgnored
            new File(logFileName).mkdirs();
            // Create new log file handler (max. 250 MB, 5 files rotated, non appending)
            logFileHandler = new FileHandler(logFileName.concat("/AndrOBD.log.%g.txt"),
                    250 * 1024 * 1024,
                    5,
                    false);
            // Set log message formatter
            logFileHandler.setFormatter(new SimpleFormatter()
            {
                final String format = "%1$tF\t%1$tT.%1$tL\t%4$s\t%3$s\t%5$s%n";

                @SuppressLint("DefaultLocale")
                @Override
                public synchronized String format(LogRecord lr)
                {
                    return String.format(format,
                            new Date(lr.getMillis()),
                            lr.getSourceClassName(),
                            lr.getLoggerName(),
                            lr.getLevel().getName(),
                            lr.getMessage()
                    );
                }
            });
            // add file logging ...
            rootLogger.addHandler(logFileHandler);
        } catch (IOException e)
        {
            // try to log error (at least with system logging)
            log.log(Level.SEVERE, logFileName, e);
        }
    }

    /**
     * Set logging levels from shared preferences
     */
    private void setLogLevels()
    {
        // get level from preferences
        Level level;
        try
        {
            level = Level.parse(prefs.getString(LOG_MASTER, "INFO"));
        } catch (Exception e)
        {
            level = Level.INFO;
        }

        // set logger main level
        MainActivity.rootLogger.setLevel(level);
    }

    /**
     * Load optional extension files which may have
     * been defined in preferences.
     * I/O is performed on a background thread to avoid blocking the main thread.
     */
    private void loadPreferredExtensions()
    {
        final String convFilePath = prefs.getString(SettingsActivity.extKeys[0], null);
        final String pidFilePath  = prefs.getString(SettingsActivity.extKeys[1], null);

        executor.execute(new Runnable()
        {
            @Override
            public void run()
            {
                final StringBuilder errors = new StringBuilder();

                // custom conversions
                if (convFilePath != null)
                {
                    try (InputStream inStr = getContentResolver().openInputStream(Uri.parse(convFilePath)))
                    {
                        if (inStr != null)
                        {
                            log.info("Load ext. conversions: " + convFilePath);
                            EcuDataItems.cnv.loadFromStream(inStr);
                        }
                    } catch (Exception e)
                    {
                        log.log(Level.SEVERE, "Load ext. conversions: ", e);
                        e.printStackTrace();
                        errors.append(e.getLocalizedMessage()).append("\n");
                    }
                }

                // custom PIDs
                if (pidFilePath != null)
                {
                    try (InputStream inStr = getContentResolver().openInputStream(Uri.parse(pidFilePath)))
                    {
                        if (inStr != null)
                        {
                            log.info("Load ext. PIDs: " + pidFilePath);
                            ObdProt.dataItems.loadFromStream(inStr);
                        }
                    } catch (Exception e)
                    {
                        log.log(Level.SEVERE, "Load ext. PIDs: ", e);
                        e.printStackTrace();
                        errors.append(e.getLocalizedMessage()).append("\n");
                    }
                }

                // show any errors on the main thread
                if (errors.length() != 0)
                {
                    mHandler.post(new Runnable()
                    {
                        @Override
                        public void run()
                        {
                            if (!isFinishing() && !isDestroyed())
                            {
                                dlgBuilder
                                        .setIcon(android.R.drawable.ic_dialog_alert)
                                        .setTitle(R.string.extension_loading)
                                        .setMessage(getString(R.string.check_cust_settings) + errors)
                                        .show();
                            }
                        }
                    });
                }
            }
        });
    }

    /**
     * Stop demo mode Thread
     */
    private void stopDemoService()
    {
        if (getMode() == MODE.DEMO || ElmProt.runDemo)
        {
            ElmProt.runDemo = false;
            Toast.makeText(this, getString(R.string.demo_stopped), Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * Start demo mode Thread
     */
    private void startDemoService()
    {
        if (getMode() != MODE.DEMO)
        {
            mode = MODE.DEMO;
            // demo counts as connected for the start screen
            adapterConnected = true;
            setStatus(getString(R.string.demo));
            Toast.makeText(this, getString(R.string.demo_started), Toast.LENGTH_SHORT).show();

            // demo is running: offer to stop it (disconnect), not to connect
            setMenuItemVisible(R.id.secure_connect_scan, false);
            setMenuItemVisible(R.id.disconnect, true);
            updateConnectButton();

            setMenuItemEnable(R.id.obd_services, true);
            /* The Thread object for processing the demo mode loop */
            Thread demoThread = new Thread(CommService.elm);
            demoThread.start();
        }
    }

    /**
     * set status message in status bar
     *
     * @param resId Resource ID of the text to be displayed
     */
    private void setStatus(int resId)
    {
        setStatus(getString(resId));
    }

    /**
     * set status message in status bar
     *
     * @param subTitle status text to be set
     */
    private void setStatus(CharSequence subTitle)
    {
        final ActionBar actionBar = getSupportActionBar();
        if (actionBar != null)
        {
            actionBar.setSubtitle(subTitle);
            // show action bar to make state change visible
            unHideActionBar();
        }
    }

    /**
     * Select file to be loaded.
     * Shows a custom dialog listing .obd files from the app's external files directory,
     * which the SAF file picker cannot browse on Android 11+ due to scoped storage restrictions.
     */
    private void selectFileToLoad()
    {
        File filesDir = getExternalFilesDir(null);
        File[] obdFiles = (filesDir != null)
            ? filesDir.listFiles((dir, name) -> name.toLowerCase().endsWith(".obd"))
            : null;

        if (obdFiles == null || obdFiles.length == 0)
        {
            Toast.makeText(this, R.string.no_obd_files_found, Toast.LENGTH_SHORT).show();
            return;
        }

        Arrays.sort(obdFiles, new Comparator<File>()
        {
            @Override
            public int compare(File a, File b)
            {
                return a.getName().compareTo(b.getName());
            }
        });
        final String[] fileNames = new String[obdFiles.length];
        for (int i = 0; i < obdFiles.length; i++)
        {
            fileNames[i] = obdFiles[i].getName();
        }
        final File[] finalFiles = obdFiles;

        new AlertDialog.Builder(this)
            .setTitle(R.string.load)
            .setItems(fileNames, (dialog, which) ->
            {
                Uri uri = FileProvider.getUriForFile(this,
                    getPackageName() + ".provider",
                    finalFiles[which]);
                loadDataFromUri(uri);
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /**
     * clear all preselections
     */
    private void clearPreselections()
    {
        for (PRESELECT selection : PRESELECT.values())
        {
            prefs.edit().remove(selection.toString()).apply();
        }
    }

    /**
     * Initiate a connect to the selected bluetooth device
     *
     * @param address bluetooth device address
     * @param secure  flag to indicate if the connection shall be secure, or not
     */
    private void connectBtDevice(String address, boolean secure)
    {
        // Get the BluetoothDevice object
        BluetoothDevice device = mBluetoothAdapter.getRemoteDevice(address);
        // Attempt to connect to the device
        mCommService = new BtCommService(this, mHandler);
        mCommService.connect(device, secure);
    }

    /**
     * Initiate a connect to the selected BLE device
     *
     * @param address bluetooth device address
     * @param secure  flag to indicate if the connection shall be secure, or not
     */
    @SuppressLint("NewApi")
    private void connectBleDevice(String address, boolean secure)
    {
        // Get the BluetoothDevice object
        BluetoothDevice device = mBluetoothAdapter.getRemoteLeDevice(address, ADDRESS_TYPE_PUBLIC);
        // Attempt to connect to the device
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR2) {
            mCommService = new BleCommService(this, mHandler);
            mCommService.connect(device, secure);
        }
    }

    /**
     * Initiate a connect to the selected network device
     *
     * @param address IP device address
     * @param port    IP port to connect to
     */
    private void connectNetworkDevice(String address, int port)
    {
        // Attempt to connect to the device
        mCommService = new NetworkCommService(this, mHandler);
        ((NetworkCommService) mCommService).connect(address, port);
    }

    /**
     * Activate desired OBD service
     *
     * @param newObdService OBD service ID to be activated
     */
    private void setObdService(int newObdService, CharSequence menuTitle)
    {
        // the bottom tab bar stays only for tab navigation
        if (!keepTabs) tabGroup = 0;
        keepTabs = false;
        // remember this as current OBD service
        obdService = newObdService;
        ignoreNrcs = false;

        // set list view
        setContentView(mListView);
        getListView().setOnItemLongClickListener(this);
        getListView().setMultiChoiceModeListener(this);
        getListView().setChoiceMode(ListView.CHOICE_MODE_SINGLE);

        // set title
        final ActionBar ab = getSupportActionBar();
        if (ab != null)
        {
            // title specified ... show it
            if (menuTitle != null)
            {
                ab.setTitle(menuTitle);
            } else
            {
                // no title specified, set to app name if no service set
                if (newObdService == ElmProt.OBD_SVC_NONE)
                {
                    ab.setTitle(getString(R.string.app_name));
                }
            }
        }
        // set protocol service
        CommService.elm.setService(newObdService, (getMode() != MODE.FILE && getMode() != MODE.OFFLINE));
        // show / hide freeze frame selector */
        Spinner ff_selector = findViewById(R.id.ff_selector);
        ff_selector.setOnItemSelectedListener(ff_selected);
        ff_selector.setAdapter(mDfcAdapter);
        ff_selector.setVisibility(
                newObdService == ObdProt.OBD_SVC_FREEZEFRAME ? View.VISIBLE : View.GONE);
        // set corresponding list adapter
        switch (newObdService)
        {
            case ObdProt.OBD_SVC_DATA:
                getListView().setChoiceMode(ListView.CHOICE_MODE_MULTIPLE_MODAL);
                // no break here
            case ObdProt.OBD_SVC_FREEZEFRAME:
                currDataAdapter = mPidAdapter;
                break;

            case ObdProt.OBD_SVC_PENDINGCODES:
            case ObdProt.OBD_SVC_PERMACODES:
            case ObdProt.OBD_SVC_READ_CODES:
                // NOT all DFC modes are supported by all vehicles, disable NRC handling for this request
                ignoreNrcs = true;
                currDataAdapter = mDfcAdapter;
                Toast.makeText(this, getString(R.string.long_press_dfc_hint), Toast.LENGTH_LONG).show();
                break;

            case ObdProt.OBD_SVC_CTRL_MODE:
                currDataAdapter = mTidAdapter;
                break;

            case ObdProt.OBD_SVC_NONE:
                setContentView(R.layout.startup_layout);
                // intentionally no break to initialize adapter
            case ObdProt.OBD_SVC_VEH_INFO:
                currDataAdapter = mVidAdapter;
                break;
        }

        // un-filter display
        setFiltered(false);

        setListAdapter(currDataAdapter);

        updateTabBar();

        // remember this as last selected service
        if (newObdService > ObdProt.OBD_SVC_NONE)
        {
            prefs.edit().putInt(PRESELECT.LAST_SERVICE.toString(), newObdService).apply();
        }
    }

    /**
     * Filter display items to just the selected ones
     */
    private void setFiltered(boolean filtered)
    {
        if (filtered)
        {
            TreeSet<Integer> selPids = new TreeSet<>();
            int[] selectedPositions = getSelectedPositions();
            for (int pos : selectedPositions)
            {
                EcuDataPv pv = (EcuDataPv) currDataAdapter.getItem(pos);
                selPids.add(pv != null ? pv.getAsInt(EcuDataPv.FID_PID) : 0);
            }
            currDataAdapter.filterPositions(selectedPositions);

            if (currDataAdapter == mPidAdapter)
                setFixedPids(selPids);
        } else
        {
            if (currDataAdapter == mPidAdapter)
                ObdProt.resetFixedPid();

            /* Return to original PV list */
            if (currDataAdapter == mPidAdapter)
            {
                currDataAdapter.setPvList(ObdProt.PidPvs);
                // append plugin measurements to data list
                currDataAdapter.addAll(mPluginPvs.values());
            } else if (currDataAdapter == mVidAdapter)
                currDataAdapter.setPvList(ObdProt.VidPvs);
            else if (currDataAdapter == mDfcAdapter)
                currDataAdapter.setPvList(ObdProt.tCodes);
            else if (currDataAdapter == mPluginDataAdapter)
                currDataAdapter.setPvList(mPluginPvs);

        }
    }

    /**
     * get the Position in model of the selected items
     *
     * @return Array of selected item positions
     */
    private int[] getSelectedPositions()
    {
        int[] selectedPositions;
        // SparseBoolArray - what a garbage data type to return ...
        final SparseBooleanArray checkedItems = getListView().getCheckedItemPositions();
        // get number of items
        int checkedItemsCount = getListView().getCheckedItemCount();
        // dimension array
        selectedPositions = new int[checkedItemsCount];
        if (checkedItemsCount > 0)
        {
            int j = 0;
            // loop through findings
            for (int i = 0; i < checkedItems.size(); i++)
            {
                // Item position in adapter
                if (checkedItems.valueAt(i))
                {
                    selectedPositions[j++] = checkedItems.keyAt(i);
                }
            }
            // trim to really detected value (workaround for invalid length reported)
            selectedPositions = Arrays.copyOf(selectedPositions, j);
        }
        String strPreselect = Arrays.toString(selectedPositions);
        log.fine("Preselection: '" + strPreselect + "'");
        // save this as last seleted positions
        prefs.edit().putString(PRESELECT.LAST_ITEMS.toString(), strPreselect)
                .apply();
        return selectedPositions;
    }

    /**
     * Set selection status on specified list item positions
     *
     * @param positions list of positions to be set
     * @return flag if selections could be applied
     */
    private boolean selectDataItems(int[] positions)
    {
        int count;
        int max;
        boolean positionsValid;

        Arrays.sort(positions);
        max = positions.length > 0 ? positions[positions.length - 1] : 0;
        count = getListAdapter().getCount();
        positionsValid = (max < count);
        // if all positions are valid for current list ...
        if (positionsValid)
        {
            // set list items as selected
            for (int i : positions)
            {
                getListView().setItemChecked(i, true);
            }
        }

        // return validity of positions
        return positionsValid;
    }

    /**
     * Handle bluetooth connection established ...
     */
    @SuppressLint("StringFormatInvalid")
    private void onConnect()
    {
        stopDemoService();

        mode = MODE.ONLINE;
        // Menu visibility will be handled by updateMenuVisibility() call in setMode
        
        setMenuItemEnable(R.id.obd_services, true);
        // display connection status
        setStatus(getString(R.string.title_connected_to, mConnectedDeviceName));
        // adapter is connected -> start screen shows the main functions instead of CONNECT
        adapterConnected = true;
        updateMenuVisibility();
        // send RESET to Elm adapter
        startTripRecording();
        CommService.elm.reset();
    }

    /**
     * Handle bluetooth connection lost ...
     */
    private void onDisconnect()
    {
        stopRecordings();
        boolean wasConnected = adapterConnected;
        adapterConnected = false;
        // handle further initialisations
        setMode(MODE.OFFLINE);
        if (wasConnected)
        {
            // connection lost: back to the start screen, CONNECT button shows up again
            Toast.makeText(this, R.string.jpp_connection_lost, Toast.LENGTH_LONG).show();
            if (CommService.elm.getService() != ObdProt.OBD_SVC_NONE)
            {
                setObdService(ObdProt.OBD_SVC_NONE, null);
            }
        }
        updateMenuVisibility();
    }

    /** the OBD adapter is really connected (not only connecting) */
    private boolean adapterConnected = false;
    /** last ELM status text for the start screen */
    private String lastElmStatusText = "";

    /**
     * Property change listener to ELM-Protocol
     *
     * @param evt the property change event to be handled
     */
    public void propertyChange(PropertyChangeEvent evt)
    {
        /* handle protocol status changes */
        if (ElmProt.PROP_STATUS.equals(evt.getPropertyName()))
        {
            // forward property change to the UI Activity
            Message msg = mHandler.obtainMessage(MESSAGE_OBD_STATE_CHANGED);
            msg.obj = evt;
            mHandler.sendMessage(msg);
        } else
        {
            if (ElmProt.PROP_NUM_CODES.equals(evt.getPropertyName()))
            {
                // forward property change to the UI Activity
                Message msg = mHandler.obtainMessage(MESSAGE_OBD_NUMCODES);
                msg.obj = evt;
                mHandler.sendMessage(msg);
            } else
            {
                if (ElmProt.PROP_ECU_ADDRESS.equals(evt.getPropertyName()))
                {
                    // forward property change to the UI Activity
                    Message msg = mHandler.obtainMessage(MESSAGE_OBD_ECUS);
                    msg.obj = evt;
                    mHandler.sendMessage(msg);
                } else
                {
                    if (ObdProt.PROP_NRC.equals(evt.getPropertyName()))
                    {
                        // forward property change to the UI Activity
                        Message msg = mHandler.obtainMessage(MESSAGE_OBD_NRC);
                        msg.obj = evt;
                        mHandler.sendMessage(msg);
                    }
                }
            }
        }
    }

    /**
     * clear OBD fault codes after a warning
     * confirmation dialog is shown and the operation is confirmed
     */
    private void clearObdFaultCodes()
    {
        dlgBuilder
                .setIcon(android.R.drawable.ic_dialog_info)
                .setTitle(R.string.obd_clearcodes)
                .setMessage(R.string.obd_clear_info)
                .setPositiveButton(android.R.string.yes,
                        new DialogInterface.OnClickListener()
                        {
                            @Override
                            public void onClick(DialogInterface dialog, int which)
                            {
                                // set service CLEAR_CODES to clear the codes
                                CommService.elm.setService(ObdProt.OBD_SVC_CLEAR_CODES);
                                // set service READ_CODES to re-read the codes
                                CommService.elm.setService(ObdProt.OBD_SVC_READ_CODES);
                            }
                        })
                .setNegativeButton(android.R.string.no, null)
                .show();
    }

    /**
     * confirm OBD test control
     * confirmation dialog is shown and the operation is confirmed
     */
    private void confirmObdTestControl(String testControlName, int service, int tid)
    {
        dlgBuilder
                .setIcon(android.R.drawable.ic_dialog_alert)
                .setTitle(testControlName)
                .setMessage(R.string.obd_test_confirm)
                .setPositiveButton(android.R.string.yes,
                        new DialogInterface.OnClickListener()
                        {
                            @Override
                            public void onClick(DialogInterface dialog, int which)
                            {
                                runObdTestControl(testControlName, service, tid);
                            }
                        })
                .setNegativeButton(android.R.string.no, null)
                .show();
    }

    /**
     * perform OBD test control
     * confirmation dialog is shown and the operation is confirmed
     */
    private void runObdTestControl(String testControlName, int service, int tid)
    {
        // start desired test TID
        char[] emptyBuffer = {};
        CommService.elm.writeTelegram(emptyBuffer, service, tid);

        // Show test progress message
        dlgBuilder
                .setIcon(android.R.drawable.ic_dialog_info)
                .setTitle(testControlName)
                .setMessage(R.string.obd_test_progress)
                .setPositiveButton(android.R.string.ok,
                        new DialogInterface.OnClickListener()
                        {
                            @Override
                            public void onClick(DialogInterface dialog, int which)
                            {
                            }
                        })
                .setNegativeButton(null, null)
                .show();
    }

    /**
     * Set new data view mode
     *
     * @param dataViewMode new data view mode
     */
    private void setDataViewMode(DATA_VIEW_MODE dataViewMode)
    {
        // if this is a real change ...
        if (dataViewMode != this.dataViewMode)
        {
            log.info(String.format("Set view mode: %s -> %s", this.dataViewMode, dataViewMode));

            switch (dataViewMode)
            {
                case LIST:
                    setFiltered(false);
                    getListView().setChoiceMode(ListView.CHOICE_MODE_MULTIPLE_MODAL);
                    this.dataViewMode = dataViewMode;
                    break;

                case FILTERED:
                    if (getListView().getCheckedItemCount() > 0)
                    {
                        setFiltered(true);
                        getListView().setChoiceMode(ListView.CHOICE_MODE_SINGLE);
                        this.dataViewMode = dataViewMode;
                    }
                    break;

                case HEADUP:
                case DASHBOARD:
                    if (getListView().getCheckedItemCount() > 0)
                    {
                        DashBoardActivity.setAdapter(getListAdapter());
                        Intent intent = new Intent(this, DashBoardActivity.class);
                        intent.putExtra(DashBoardActivity.POSITIONS, getSelectedPositions());
                        intent.putExtra(DashBoardActivity.RES_ID,
                                dataViewMode == DATA_VIEW_MODE.DASHBOARD
                                        ? R.layout.dashboard
                                        : R.layout.head_up);
                        startActivityForResult(intent, REQUEST_GRAPH_DISPLAY_DONE);
                        this.dataViewMode = dataViewMode;
                    }
                    break;

                case CHART:
                    if (getListView().getCheckedItemCount() > 0)
                    {
                        ChartActivity.setAdapter(getListAdapter());
                        Intent intent = new Intent(this, ChartActivity.class);
                        intent.putExtra(ChartActivity.POSITIONS, getSelectedPositions());
                        intent.putExtra(ChartActivity.LIVE_UPDATE, Set.of(MODE.ONLINE, MODE.DEMO).contains(getMode()));
                        startActivityForResult(intent, REQUEST_GRAPH_DISPLAY_DONE);
                        this.dataViewMode = dataViewMode;
                    }
                    break;
            }

            // remember this as the last data view mode (if not regular list)
            if (dataViewMode != DATA_VIEW_MODE.LIST)
            {
                prefs.edit().putString(PRESELECT.LAST_VIEW_MODE.toString(), dataViewMode.toString())
                        .apply();
            }
        }
    }

    @Override
    public void onDataListUpdate(String csvString)
    {
        log.log(Level.FINE, "PluginDataList: " + csvString);
        // append unknown items to list of known items
        synchronized (mPluginPvs)
        {
            for (String csvLine : csvString.split("\n"))
            {
                String[] fields = csvLine.split(";");
                if (fields.length >= Plugin.CsvField.values().length)
                {
                    // check if PV already is known ...
                    PluginDataPv pv = (PluginDataPv) mPluginPvs.get(fields[Plugin.CsvField.MNEMONIC.ordinal()]);
                    // if not, create a new one
                    if (pv == null)
                    {
                        pv = new PluginDataPv();
                    }
                    // fill field content
                    for (Plugin.CsvField fld : Plugin.CsvField.values())
                    {
                        try
                        {
                            // if content is numeric, set numeric value
                            Double value = Double.valueOf(fields[fld.ordinal()]);
                            pv.put(csvFidMap[fld.ordinal()], value);
                        } catch (Exception ex)
                        {
                            pv.put(csvFidMap[fld.ordinal()], fields[fld.ordinal()]);
                        }
                    }
                    // add/update into pv list
                    mPluginPvs.put(pv.getKeyValue(), pv);
                }
            }
        }
    }

    @Override
    public void onDataUpdate(String key, String value)
    {
        log.log(Level.FINE, "PluginData: " + key + "=" + value);
        // Update value of plugin data item
        synchronized (mPluginPvs)
        {
            ProcessVar pv = (ProcessVar) mPluginPvs.get(key);
            if (pv != null)
            {
                try
                {
                    // if content is numeric, set numeric value
                    Double numVal = Double.valueOf(value);
                    pv.put(EcuDataPv.FIELDS[EcuDataPv.FID_VALUE], numVal);
                } catch (Exception ex)
                {
                    pv.put(EcuDataPv.FIELDS[EcuDataPv.FID_VALUE], value);
                }
            }
        }
    }

    /*
     * Implementations of PluginManager data interface callbacks
     */

    /**
     * operating modes
     */
    public enum MODE
    {
        OFFLINE,//< OFFLINE mode
        ONLINE,    //< ONLINE mode
        DEMO,    //< DEMO mode
        FILE,   //< FILE mode
    }

    /**
     * data view modes
     */
    public enum DATA_VIEW_MODE
    {
        LIST,       //< data list (un-filtered)
        FILTERED,   //< data list (filtered)
        DASHBOARD,  //< dashboard
        HEADUP,     //< Head up display
        CHART,        //< Chart display
    }

    /**
     * Preselection types
     */
    public enum PRESELECT
    {
        LAST_DEV_ADDRESS,
        LAST_ECU_ADDRESS,
        LAST_SERVICE,
        LAST_ITEMS,
        LAST_VIEW_MODE,
    }
}
