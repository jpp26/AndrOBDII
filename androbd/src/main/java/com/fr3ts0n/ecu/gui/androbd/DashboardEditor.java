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
}
