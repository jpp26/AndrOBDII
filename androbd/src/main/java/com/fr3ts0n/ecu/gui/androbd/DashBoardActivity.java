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

import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Handler;
import android.os.Message;
import android.os.PowerManager;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ListAdapter;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.viewpager.widget.PagerAdapter;
import androidx.viewpager.widget.ViewPager;

import com.fr3ts0n.ecu.EcuDataItem;
import com.fr3ts0n.ecu.EcuDataItems;
import com.fr3ts0n.ecu.EcuDataPv;
import com.fr3ts0n.ecu.prot.obd.ObdProt;
import com.fr3ts0n.pvs.PvChangeEvent;
import com.fr3ts0n.pvs.PvChangeListener;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.HashSet;
import java.util.Objects;


/**
 * Display selected data items as dashboard
 */
public class DashBoardActivity extends AppCompatActivity
		implements PvChangeListener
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
	 * the wake lock to keep app communication alive
	 */
	private PowerManager.WakeLock wakeLock;
	private transient ViewPager pager;
	private transient GaugePagerAdapter pagerAdapter;

	/** gauges of each page */
	private final ArrayList<ArrayList<EcuDataPv>> pages = new ArrayList<>();
	/** views currently showing a measurement */
	private final IdentityHashMap<EcuDataPv, GaugeView> gauges = new IdentityHashMap<>();
	private int page = 0;

	/** Map to uniquely collect PID numbers */
	private final HashSet<Integer> pidNumbers = new HashSet<>();

	protected static final int MESSAGE_UPDATE_VIEW = 1;

	private static ListAdapter mAdapter = null;
	/** record positions to be charted */
	private transient int[] positions;

	/** data adapter as source of display data */
	public static ListAdapter getAdapter()
	{
		return mAdapter;
	}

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
			if (msg.what == MESSAGE_UPDATE_VIEW)
			{
				EcuDataPv currPv = (EcuDataPv) msg.obj;
				GaugeView gauge = gauges.get(currPv);
				Object val = currPv.get(EcuDataPv.FID_VALUE);
				if (gauge != null && val instanceof Number)
				{
					gauge.setValue(((Number) val).floatValue());
				}
			}
		}
	};

	/** true if the shown pages are the user's dashboard (not a list selection) */
	private boolean isUserDashboard()
	{
		return mnemonics != null;
	}

	/** (re-)build all pages: start, edit, orientation change */
	void updateDashboardScaling()
	{
		removeListeners();
		pages.clear();
		if (isUserDashboard())
		{
			for (ArrayList<String> names : DashboardEditor.getPages())
			{
				ArrayList<EcuDataPv> pvs = new ArrayList<>();
				for (String mnemonic : names)
				{
					EcuDataItem item = EcuDataItems.byMnemonic.get(mnemonic);
					if (item != null && item.pv != null) pvs.add(item.pv);
				}
				pages.add(pvs);
			}
		}
		else if (positions != null && mAdapter != null)
		{
			ArrayList<EcuDataPv> pvs = new ArrayList<>();
			for (int position : positions)
			{
				EcuDataPv currPv = (EcuDataPv) mAdapter.getItem(position);
				if (currPv == null) continue;
				if (pvs.size() == DashboardEditor.PAGE_SIZE)
				{
					pages.add(pvs);
					pvs = new ArrayList<>();
				}
				pvs.add(currPv);
			}
			pages.add(pvs);
		}
		if (pages.isEmpty()) pages.add(new ArrayList<>());
		page = Math.max(0, Math.min(page, pages.size() - 1));

		for (ArrayList<EcuDataPv> pvs : pages)
		{
			for (EcuDataPv pv : pvs) pv.addPvChangeListener(this, PvChangeEvent.PV_MODIFIED);
		}
		gauges.clear();
		int target = page;
		pager.setAdapter(pagerAdapter);
		pager.setCurrentItem(target, false);
		page = target;
		updateDots();
		limitPids();
	}

	/** request only the measurements of the visible page from the vehicle */
	private void limitPids()
	{
		pidNumbers.clear();
		if (page < pages.size())
		{
			for (EcuDataPv pv : pages.get(page)) pidNumbers.add(pv.getAsInt(EcuDataPv.FID_PID));
		}
		ObdProt.resetFixedPid();
		MainActivity.setFixedPids(pidNumbers);
	}

	private void removeListeners()
	{
		for (ArrayList<EcuDataPv> pvs : pages)
		{
			for (EcuDataPv pv : pvs) pv.removePvChangeListener(this);
		}
	}

	/** page indicator below the gauges */
	private void updateDots()
	{
		TextView dots = findViewById(R.id.page_dots);
		if (dots == null) return;
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < pages.size(); i++)
		{
			if (i > 0) sb.append("  ");
			sb.append(i == page ? "\u25CF" : "\u25CB");
		}
		dots.setText(sb);
		dots.setVisibility(pages.size() > 1 ? View.VISIBLE : View.GONE);
	}

	private GaugeView createGauge(EcuDataPv pv)
	{
		GaugeView gauge = new GaugeView(this);
		Object rawMin = pv.get(EcuDataPv.FID_MIN);
		Object rawMax = pv.get(EcuDataPv.FID_MAX);
		float min = (rawMin instanceof Number) ? ((Number) rawMin).floatValue() : 0f;
		float max = (rawMax instanceof Number) ? ((Number) rawMax).floatValue() : 255f;
		if (max <= min) max = min + 1f;
		gauge.configure(String.valueOf(pv.get(EcuDataPv.FID_DESCRIPT)), pv.getUnits(),
			(String) pv.get(EcuDataPv.FID_FORMAT), min, max);
		Object value = pv.get(EcuDataPv.FID_VALUE);
		if (value instanceof Number) gauge.setValue(((Number) value).floatValue());
		gauge.setOnLongClickListener(v ->
		{
			onGaugeLongClick(pv);
			return true;
		});
		gauges.put(pv, gauge);
		return gauge;
	}

	/** one view per dashboard page, swiped horizontally */
	private class GaugePagerAdapter extends PagerAdapter
	{
		@Override
		public int getCount()
		{
			return pages.size();
		}

		@Override
		public boolean isViewFromObject(@NonNull View view, @NonNull Object object)
		{
			return view == object;
		}

		@NonNull
		@Override
		public Object instantiateItem(@NonNull ViewGroup container, int position)
		{
			GaugePage view = new GaugePage(DashBoardActivity.this);
			// keep the edit button free
			float dp = getResources().getDisplayMetrics().density;
			if (findViewById(R.id.btn_edit) != null) view.setPadding(0, (int) (44 * dp), 0, 0);
			for (EcuDataPv pv : pages.get(position)) view.addView(createGauge(pv));
			container.addView(view);
			return view;
		}

		@Override
		public void destroyItem(@NonNull ViewGroup container, int position, @NonNull Object object)
		{
			GaugePage view = (GaugePage) object;
			for (int i = 0; i < view.getChildCount(); i++)
			{
				gauges.values().remove(view.getChildAt(i));
			}
			container.removeView(view);
		}

		@Override
		public int getItemPosition(@NonNull Object object)
		{
			return POSITION_NONE;
		}
	}

	/** show the user dashboard after it has been edited */
	private void showUserDashboard(int newPage)
	{
		removeListeners();
		pages.clear();
		mnemonics = DashboardEditor.getItems().toArray(new String[0]);
		page = newPage;
		updateDashboardScaling();
	}

	/** edit button: sensors and pages */
	public void onEditClicked(View view)
	{
		// a list selection is only displayed: editing switches to the user dashboard
		if (!isUserDashboard()) showUserDashboard(0);
		String[] actions = {
			getString(R.string.jpp_add_sensor),
			getString(R.string.jpp_add_page),
			getString(R.string.jpp_remove_page),
			getString(R.string.jpp_dashboard_default)
		};
		new AlertDialog.Builder(this).setItems(actions, (dialog, which) ->
		{
			ArrayList<ArrayList<String>> layout = DashboardEditor.getPages();
			switch (which)
			{
				case 0:
					addSensors();
					break;
				case 1:
					layout.add(page + 1, new ArrayList<>());
					DashboardEditor.savePages(layout);
					showUserDashboard(page + 1);
					break;
				case 2:
					if (layout.size() > 1) layout.remove(page);
					else layout.get(0).clear();
					DashboardEditor.savePages(layout);
					showUserDashboard(page);
					break;
				default:
					DashboardEditor.resetPages();
					showUserDashboard(0);
			}
		}).show();
	}

	/** add sensors to the visible page, overflow goes to new pages after it */
	private void addSensors()
	{
		DashboardEditor.pickSensors(this, false, picked ->
		{
			ArrayList<ArrayList<String>> layout = DashboardEditor.getPages();
			int target = page;
			int first = -1;
			for (String mnemonic : picked)
			{
				if (layout.get(target).size() >= DashboardEditor.PAGE_SIZE)
				{
					layout.add(++target, new ArrayList<>());
				}
				layout.get(target).add(mnemonic);
				if (first < 0) first = target;
			}
			DashboardEditor.savePages(layout);
			showUserDashboard(first < 0 ? page : first);
		});
	}

	/** long press on a gauge: change, move, remove or customize it */
	private void onGaugeLongClick(EcuDataPv pv)
	{
		if (!isUserDashboard())
		{
			customize(pv);
			return;
		}
		String mnemonic = String.valueOf(pv.get(EcuDataPv.FID_MNEMONIC));
		String[] actions = {
			getString(R.string.jpp_change_sensor),
			getString(R.string.jpp_move_before),
			getString(R.string.jpp_move_after),
			getString(R.string.jpp_remove_sensor),
			getString(R.string.jpp_customize_sensor)
		};
		new AlertDialog.Builder(this)
			.setTitle(String.valueOf(pv.get(EcuDataPv.FID_DESCRIPT)))
			.setItems(actions, (dialog, which) ->
			{
				ArrayList<ArrayList<String>> layout = DashboardEditor.getPages();
				ArrayList<String> current = layout.get(page);
				int index = current.indexOf(mnemonic);
				if (index < 0) return;
				switch (which)
				{
					case 0:
						DashboardEditor.pickSensors(this, true, picked ->
						{
							current.set(index, picked.get(0));
							DashboardEditor.savePages(layout);
							showUserDashboard(page);
						});
						return;
					case 1:
						if (index > 0) Collections.swap(current, index, index - 1);
						break;
					case 2:
						if (index < current.size() - 1) Collections.swap(current, index, index + 1);
						break;
					case 3:
						current.remove(index);
						break;
					default:
						customize(pv);
						return;
				}
				DashboardEditor.savePages(layout);
				showUserDashboard(page);
			}).show();
	}

	private void customize(EcuDataPv pv)
	{
		PidCustomization.item = EcuDataItems.byMnemonic.get(pv.get(EcuDataPv.FID_MNEMONIC));
		startActivity(new Intent(this, PidCustomization.class));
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
		pager = findViewById(R.id.pager);
		pagerAdapter = new GaugePagerAdapter();
		pager.addOnPageChangeListener(new ViewPager.SimpleOnPageChangeListener()
		{
			@Override
			public void onPageSelected(int position)
			{
				page = position;
				updateDots();
				limitPids();
			}
		});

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
		removeListeners();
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
		// build the pages, limits the requested PIDs to the visible one
		updateDashboardScaling();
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
		removeListeners();
		super.onPause();
	}

	@Override
	public void pvChanged(PvChangeEvent event)
	{
		if(event.getKey().equals(EcuDataPv.FIELDS[EcuDataPv.FID_VALUE])
				&& event.getValue() instanceof Number)
		{
			mHandler.sendMessage(mHandler.obtainMessage(MESSAGE_UPDATE_VIEW, event.getSource()));
		}
	}
}
