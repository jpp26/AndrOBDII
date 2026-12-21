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

import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Handler;
import android.os.Message;
import android.os.PowerManager;
import android.util.DisplayMetrics;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.GridView;
import android.widget.ListAdapter;
import android.widget.TextView;

import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;

import com.fr3ts0n.ecu.EcuDataItem;
import com.fr3ts0n.ecu.EcuDataItems;
import com.fr3ts0n.ecu.EcuDataPv;
import com.fr3ts0n.ecu.prot.obd.ObdProt;
import com.fr3ts0n.pvs.PvChangeEvent;
import com.fr3ts0n.pvs.PvChangeListener;
import com.github.anastr.speedviewlib.Gauge;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Objects;


/**
 * Display selected data items as dashboard
 */
public class DashBoardActivity extends AppCompatActivity
		implements PvChangeListener, AdapterView.OnItemLongClickListener
{
	/**
	 * For passing the index number of the <code>Sensor</code> in its
	 * <code>SensorManager</code>
	 */
	public static final String POSITIONS = "POSITIONS";
	/**
	 * For passing the resource id of the <code>dashboard display</code>
	 */
	public static final String RES_ID = "RES_ID";
	/**
	 * For passing the mnemonics of the measurements to be shown (user dashboard)
	 */
	public static final String MNEMONICS = "MNEMONICS";

	/** mnemonics of the user dashboard (null if started with list positions) */
	private transient String[] mnemonics;

	/** re-apply the PID limitation, the vehicle's PID list may arrive after start */
	private final Runnable fixedPidRefresher = new Runnable()
	{
		@Override
		public void run()
		{
			if (!pidNumbers.isEmpty())
			{
				ObdProt.resetFixedPid();
				MainActivity.setFixedPids(pidNumbers);
			}
			mHandler.postDelayed(this, 3000);
		}
	};

	/**
	 * Minimum size for gauges to be displayed
	 */
	private static int MIN_GAUGE_SIZE = 300; /* dp */

	/**
	 * the wake lock to keep app communication alive
	 */
	private PowerManager.WakeLock wakeLock;
	private transient ObdGaugeAdapter adapter;
	private transient GridView grid;

	/** gauges per page */
	private static final int PAGE_SIZE = 6;
	/** all gauges of the dashboard */
	private final ArrayList<EcuDataPv> allPvs = new ArrayList<>();
	private int page = 0;
	private int pageCount = 1;
	/** detects the swipe between pages */
	private GestureDetector flingDetector;

	/** Map to uniquely collect PID numbers */
	private final HashSet<Integer> pidNumbers = new HashSet<>();

	protected static final int MESSAGE_UPDATE_VIEW = 1;

	private static ListAdapter mAdapter = null;
	/** display metrics */
	private static final DisplayMetrics metrics = new DisplayMetrics();

	/** record positions to be charted */
	private transient int[] positions;

	/** data adapter as source of display data */
	public static ListAdapter getAdapter()
	{
		return mAdapter;
	}

	// screen distribution matrix
	private static final int[][] rowCols=
	{
		{1,1},{1,1},{2,1},{2,2},{2,2},{3,2},{3,2},{4,2},{4,2},{3,3},
		{4,3},{4,3},{4,3},{4,4},{4,4},{4,4},{4,4},{5,4},{5,4},{5,4},{5,4}
	};


	/**
	 * Set list adapter as data source of display
	 * @param Adapter List adapter
	 */
	public static void setAdapter(ListAdapter Adapter)
	{
		mAdapter = Adapter;
	}

	/**
	 * Handle message requests using modern Handler implementation
	 */
	protected transient final Handler mHandler = new Handler(android.os.Looper.getMainLooper())
	{
		@Override
		public void handleMessage(Message msg)
		{

			switch (msg.what)
			{
				case MESSAGE_UPDATE_VIEW:
					EcuDataPv currPv = (EcuDataPv)msg.obj;
					View itemView = grid.getChildAt(msg.arg1);
					if(itemView != null)
					{
						Gauge gauge = itemView.findViewById(R.id.chart);
						if(gauge != null)
						{
							Object val = currPv.get(EcuDataPv.FID_VALUE);
							if (val instanceof Number) gauge.speedTo(((Number) val).floatValue());
						}
					}
					break;
			}
		}
	};

	/**
	 * Update scaling of dashboard items
	 *
	 * Used for:
	 * - start/resume activity
	 * - screen size / orientation change
	 */
	void updateDashboardScaling()
	{
		getWindowManager().getDefaultDisplay().getMetrics(metrics);
		boolean landscape = metrics.widthPixels > metrics.heightPixels;
		// 2 x 3 gauges per page (3 x 2 in landscape)
		grid.setNumColumns(landscape ? 3 : 2);

		allPvs.clear();
		pidNumbers.clear();
		if (mnemonics != null)
		{
			// user dashboard: measurements selected by mnemonic
			for (String mnemonic : mnemonics)
			{
				EcuDataItem item = EcuDataItems.byMnemonic.get(mnemonic);
				if (item == null || item.pv == null) continue;
				pidNumbers.add(item.pid);
				allPvs.add(item.pv);
			}
		}
		else if (positions != null && mAdapter != null)
		{
			for (int position : positions)
			{
				// get corresponding Process variable
				EcuDataPv currPv = (EcuDataPv) mAdapter.getItem(position);
				if (currPv != null)
				{
					pidNumbers.add(currPv.getAsInt(EcuDataPv.FID_PID));
					allPvs.add(currPv);
				}
			}
		}
		pageCount = Math.max(1, (allPvs.size() + PAGE_SIZE - 1) / PAGE_SIZE);
		if (page >= pageCount) page = pageCount - 1;
		// show once the grid has its final size (needed to size the gauges)
		grid.post(this::showPage);
	}

	/** show the gauges of the current page */
	private void showPage()
	{
		if (grid.getWidth() == 0 || grid.getHeight() == 0)
		{
			// not laid out yet: try again after the layout pass
			grid.post(this::showPage);
			return;
		}
		// one cell per gauge: PAGE_SIZE gauges fill the page, each gauge is a full circle
		int cols = grid.getNumColumns();
		int rows = (PAGE_SIZE + cols - 1) / cols;
		float dp = getResources().getDisplayMetrics().density;
		int cellW = grid.getWidth() / cols;
		int cellH = (grid.getHeight() - grid.getPaddingTop()) / rows;
		int side = Math.max(0, Math.min(cellW - (int) (20 * dp), cellH - (int) (56 * dp)));
		adapter.setCellSize(cellH, side);
		for (EcuDataPv pv : allPvs)
		{
			pv.removePvChangeListener(this);
		}
		adapter.clear();
		int from = page * PAGE_SIZE;
		int to = Math.min(allPvs.size(), from + PAGE_SIZE);
		for (int i = from; i < to; i++)
		{
			EcuDataPv pv = allPvs.get(i);
			adapter.add(pv);
			pv.addPvChangeListener(this, PvChangeEvent.PV_MODIFIED);
		}
		grid.setAdapter(adapter);
		updateDots();
	}

	/** page indicator below the gauges */
	private void updateDots()
	{
		TextView dots = findViewById(R.id.page_dots);
		if (dots == null) return;
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < pageCount; i++)
		{
			if (i > 0) sb.append("  ");
			sb.append(i == page ? "\u25CF" : "\u25CB");
		}
		dots.setText(sb);
		dots.setVisibility(pageCount > 1 ? View.VISIBLE : View.GONE);
	}

	/** go to the next (+1) or previous (-1) page */
	private void changePage(int delta)
	{
		int newPage = Math.max(0, Math.min(pageCount - 1, page + delta));
		if (newPage != page)
		{
			page = newPage;
			showPage();
		}
	}

	/** swipe left / right changes the page */
	@Override
	public boolean dispatchTouchEvent(MotionEvent ev)
	{
		if (flingDetector != null) flingDetector.onTouchEvent(ev);
		return super.dispatchTouchEvent(ev);
	}

	/** edit button: choose the gauges of the dashboard without leaving the screen */
	public void onEditClicked(View view)
	{
		DashboardEditor.show(this, () ->
		{
			mnemonics = DashboardEditor.getItems().toArray(new String[0]);
			page = 0;
			updateDashboardScaling();
			ObdProt.resetFixedPid();
			MainActivity.setFixedPids(pidNumbers);
		});
	}

	@Override
	public void onCreate(Bundle savedInstanceState)
	{
		// Apply locale before anything else
		SettingsActivity.applyLocale(this);

		super.onCreate(savedInstanceState);
		// set to full screen
		getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);

		// keep main display on?
		if(MainActivity.prefs.getBoolean("keep_screen_on", false))
		{
			getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
		}
		// hide the action bar
		ActionBar actionBar = getSupportActionBar();
		if (actionBar != null) actionBar.hide();

		// prevent activity from falling asleep
		PowerManager powerManager = (PowerManager) getSystemService(POWER_SERVICE);
		wakeLock = Objects.requireNonNull(powerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
			getString(R.string.app_name));
		wakeLock.acquire();

		// set the desired content screen
		int resId = getIntent().getIntExtra(RES_ID, R.layout.dashboard);
		setContentView(resId);
		grid = findViewById(android.R.id.list);
		grid.setOnItemLongClickListener(this);
		flingDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener()
		{
			@Override
			public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy)
			{
				if (e1 == null) return false;
				float dx = e2.getX() - e1.getX();
				float dy = e2.getY() - e1.getY();
				if (Math.abs(dx) > 150 && Math.abs(dx) > 2 * Math.abs(dy))
				{
					changePage(dx < 0 ? 1 : -1);
					return true;
				}
				return false;
			}
		});

		// create data adapter
		adapter = new ObdGaugeAdapter( this,
									   R.layout.obd_gauge);

		/* get PIDs to be shown */
		positions = getIntent().getIntArrayExtra(POSITIONS);
		mnemonics = getIntent().getStringArrayExtra(MNEMONICS);
	}

	/**
	 * Handle destroy of the Activity
	 */
	@Override
	protected void onDestroy()
	{
		// reset PID limiting
		ObdProt.resetFixedPid();
		adapter.clear();
		// allow sleeping again
		wakeLock.release();
		super.onDestroy();
	}

	/* (non-Javadoc)
	 * @see android.app.Activity#onResume()
	 */
	@Override
	protected void onResume()
	{
		super.onResume();
		// set scaling of dashboard items
		updateDashboardScaling();
		// limit selected PIDs to selection
		ObdProt.resetFixedPid();
		MainActivity.setFixedPids(pidNumbers);
		// keep the limitation when the vehicle's PID list arrives later
		mHandler.removeCallbacks(fixedPidRefresher);
		mHandler.postDelayed(fixedPidRefresher, 3000);
	}

	@Override
	public void onConfigurationChanged(Configuration newConfig)
	{
		super.onConfigurationChanged(newConfig);
		updateDashboardScaling();
	}

	/* (non-Javadoc)
	 * @see android.app.Activity#onPause()
	 */
	@Override
	protected void onPause()
	{
		mHandler.removeCallbacks(fixedPidRefresher);
		adapter.clear();
		super.onPause();
	}

	@Override
	public void pvChanged(PvChangeEvent event)
	{
		if(event.getKey().equals(EcuDataPv.FIELDS[EcuDataPv.FID_VALUE])
				&& event.getValue() instanceof Number)
		{
			int pos = adapter.getPosition((EcuDataPv)event.getSource());
			Message msg = mHandler.obtainMessage(MESSAGE_UPDATE_VIEW, pos,0, event.getSource());
			mHandler.sendMessage(msg);
		}
	}

	@Override
	public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id)
	{
		// Set data item to be customized
		EcuDataPv pv = adapter.getItem(position);
		EcuDataItem item = EcuDataItems.byMnemonic.get(pv.get(EcuDataPv.FID_MNEMONIC));
		PidCustomization.item = item;

		// start customization ...
		Intent intent = new Intent(this, PidCustomization.class);
		startActivity(intent);

		return true;
	}
}
