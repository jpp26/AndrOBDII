package com.fr3ts0n.ecu.gui.androbd;

import android.app.AlertDialog;
import android.content.Context;
import android.text.TextUtils;

import com.fr3ts0n.ecu.BitmapConversion;
import com.fr3ts0n.ecu.EcuDataItem;
import com.fr3ts0n.ecu.EcuDataItems;
import com.fr3ts0n.ecu.EcuDataPv;
import com.fr3ts0n.ecu.HashConversion;
import com.fr3ts0n.ecu.prot.obd.ObdProt;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;

/**
 * Selection of the gauges of the user's dashboard
 */
final class DashboardEditor
{
	/** preference key for the user's dashboard gauges (comma separated mnemonics) */
	static final String PREF = "jpp_dashboard_items";
	/** default dashboard: speed, rpm, coolant temperature, short / long term fuel trim */
	static final String DEFAULT =
		"vehicle_speed,engine_speed,engine_coolant_temperature,fuel_trim_short_b1,fuel_trim_long_b1";

	/** preference key for the page layout: pages split by '|', gauges by ',' */
	private static final String PREF_PAGES = "jpp_dashboard_pages";
	/** gauges per page */
	static final int PAGE_SIZE = 6;

	private DashboardEditor()
	{
	}

	/** get the user's dashboard gauges in display order */
	static ArrayList<String> getItems()
	{
		return getItems(PREF, DEFAULT);
	}

	/** get the selected measurements stored under a preference key */
	static ArrayList<String> getItems(String prefKey, String defaultValue)
	{
		ArrayList<String> result = new ArrayList<>();
		String value = MainActivity.prefs.getString(prefKey, defaultValue);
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

	/**
	 * Let the user choose the gauges of the dashboard
	 *
	 * @param context so far the activity showing the dialog
	 * @param onSaved called after the selection has been stored (may be null)
	 */
	static void show(Context context, final Runnable onSaved)
	{
		show(context, PREF, DEFAULT, R.string.jpp_customize_dashboard, onSaved);
	}

	/** same, for any list of measurements (dashboard, logs) */
	static void show(Context context, final String prefKey, final String defaultValue,
					 int titleRes, final Runnable onSaved)
	{
		// offer what the connected vehicle supports, otherwise all known measurements
		final ArrayList<EcuDataItem> candidates = new ArrayList<>();
		HashSet<String> supported = new HashSet<>();
		for (Object pv : ObdProt.PidPvs.values())
		{
			if (pv instanceof EcuDataPv)
			{
				supported.add(String.valueOf(((EcuDataPv) pv).get(EcuDataPv.FID_MNEMONIC)));
			}
		}
		for (EcuDataItem item : ObdProt.dataItems.getSvcDataItems(ObdProt.OBD_SVC_DATA))
		{
			String m = String.valueOf(item.pv.get(EcuDataPv.FID_MNEMONIC));
			// gauges need numeric values (no state lists / bit maps)
			Object cnv = (item.cnv != null) ? item.cnv[EcuDataItem.cnvSystem] : null;
			if (cnv instanceof HashConversion || cnv instanceof BitmapConversion)
			{
				continue;
			}
			if (supported.isEmpty() || supported.contains(m))
			{
				candidates.add(item);
			}
		}
		Collections.sort(candidates, (a, b) -> String.valueOf(a.label).compareTo(String.valueOf(b.label)));

		final ArrayList<String> selection = getItems(prefKey, defaultValue);
		final String[] labels = new String[candidates.size()];
		final boolean[] checked = new boolean[candidates.size()];
		for (int i = 0; i < candidates.size(); i++)
		{
			EcuDataItem item = candidates.get(i);
			labels[i] = item.label;
			checked[i] = selection.contains(String.valueOf(item.pv.get(EcuDataPv.FID_MNEMONIC)));
		}

		new AlertDialog.Builder(context)
			.setTitle(titleRes)
			.setMultiChoiceItems(labels, checked, (dialog, which, isChecked) ->
			{
				String m = String.valueOf(candidates.get(which).pv.get(EcuDataPv.FID_MNEMONIC));
				if (isChecked)
				{
					if (!selection.contains(m)) selection.add(m);
				} else
				{
					selection.remove(m);
				}
			})
			.setPositiveButton(android.R.string.ok, (dialog, which) ->
			{
				MainActivity.prefs.edit().putString(prefKey, TextUtils.join(",", selection)).apply();
				if (onSaved != null) onSaved.run();
			})
			.setNeutralButton(R.string.jpp_dashboard_default, (dialog, which) ->
			{
				MainActivity.prefs.edit().putString(prefKey, defaultValue).apply();
				if (onSaved != null) onSaved.run();
			})
			.setNegativeButton(android.R.string.cancel, null)
			.show();
	}

	/**
	 * Get the dashboard pages. The selection (PREF) may also be changed from the
	 * start screen, so the stored layout is matched against it.
	 */
	static ArrayList<ArrayList<String>> getPages()
	{
		ArrayList<String> remaining = getItems();
		ArrayList<ArrayList<String>> pages = new ArrayList<>();
		String layout = MainActivity.prefs.getString(PREF_PAGES, "");
		if (!layout.isEmpty())
		{
			for (String part : layout.split("\\|", -1))
			{
				ArrayList<String> page = new ArrayList<>();
				for (String m : part.split(","))
				{
					if (remaining.remove(m)) page.add(m);
				}
				pages.add(page);
			}
		}
		if (pages.isEmpty()) pages.add(new ArrayList<>());
		for (String m : remaining)
		{
			if (pages.get(pages.size() - 1).size() >= PAGE_SIZE) pages.add(new ArrayList<>());
			pages.get(pages.size() - 1).add(m);
		}
		return pages;
	}

	/** store the page layout and the resulting selection */
	static void savePages(ArrayList<ArrayList<String>> pages)
	{
		ArrayList<String> all = new ArrayList<>();
		ArrayList<String> layout = new ArrayList<>();
		for (ArrayList<String> page : pages)
		{
			all.addAll(page);
			layout.add(TextUtils.join(",", page));
		}
		MainActivity.prefs.edit()
			.putString(PREF, TextUtils.join(",", all))
			.putString(PREF_PAGES, TextUtils.join("|", layout))
			.apply();
	}

	/** back to the default dashboard */
	static void resetPages()
	{
		MainActivity.prefs.edit().remove(PREF).remove(PREF_PAGES).apply();
	}

	/**
	 * Choose sensors which are not on the dashboard yet. All numeric sensors are
	 * offered, the ones reported by the connected vehicle come first.
	 *
	 * @param replace true to pick exactly one sensor
	 */
	static void pickSensors(Context context, boolean replace,
							final Consumer onPicked)
	{
		HashSet<String> supported = new HashSet<>();
		for (Object pv : ObdProt.PidPvs.values())
		{
			if (pv instanceof EcuDataPv)
			{
				Object m = ((EcuDataPv) pv).get(EcuDataPv.FID_MNEMONIC);
				if (m != null) supported.add(String.valueOf(m));
			}
		}
		ArrayList<String> used = getItems();
		final ArrayList<String[]> candidates = new ArrayList<>();
		for (EcuDataItem item : ObdProt.dataItems.getSvcDataItems(ObdProt.OBD_SVC_DATA))
		{
			String m = String.valueOf(item.pv.get(EcuDataPv.FID_MNEMONIC));
			Object cnv = (item.cnv != null) ? item.cnv[EcuDataItem.cnvSystem] : null;
			if (cnv instanceof HashConversion || cnv instanceof BitmapConversion || used.contains(m))
			{
				continue;
			}
			boolean available = supported.isEmpty() || supported.contains(m);
			String label = available ? item.label
				: item.label + " " + context.getString(R.string.jpp_sensor_unavailable);
			candidates.add(new String[]{available ? "0" : "1", label, m});
		}
		Collections.sort(candidates, (a, b) ->
			a[0].equals(b[0]) ? a[1].compareTo(b[1]) : a[0].compareTo(b[0]));

		final String[] labels = new String[candidates.size()];
		for (int i = 0; i < labels.length; i++) labels[i] = candidates.get(i)[1];

		AlertDialog.Builder builder = new AlertDialog.Builder(context)
			.setTitle(R.string.jpp_add_sensor)
			.setNegativeButton(android.R.string.cancel, null);
		final ArrayList<String> picked = new ArrayList<>();
		if (replace)
		{
			builder.setItems(labels, (dialog, which) ->
			{
				picked.add(candidates.get(which)[2]);
				onPicked.accept(picked);
			});
		}
		else
		{
			builder.setMultiChoiceItems(labels, new boolean[labels.length], (dialog, which, isChecked) ->
			{
				if (isChecked) picked.add(candidates.get(which)[2]);
				else picked.remove(candidates.get(which)[2]);
			}).setPositiveButton(android.R.string.ok, (dialog, which) -> onPicked.accept(picked));
		}
		builder.show();
	}

	/** receiver of the picked sensors (java.util.function needs API 24) */
	interface Consumer
	{
		void accept(ArrayList<String> mnemonics);
	}
}
