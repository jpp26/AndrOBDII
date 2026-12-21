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

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.LinearLayout;
import android.widget.ArrayAdapter;
import android.widget.TextView;

import com.fr3ts0n.ecu.EcuDataPv;
import com.github.anastr.speedviewlib.AwesomeSpeedometer;
import com.github.anastr.speedviewlib.Gauge;

import java.text.DecimalFormat;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.Objects;

/**
 * Adapter for OBD data gauge display
 *
 * @author erwin
 */
class ObdGaugeAdapter extends ArrayAdapter<EcuDataPv>
{
	private final transient LayoutInflater mInflater;
	private static int resourceId;

	/** format for numeric labels */
	private static final NumberFormat labelFormat = new DecimalFormat("0;-#");

	static class ViewHolder
	{
		Gauge gauge;
		TextView tvDescr;
	}

	public ObdGaugeAdapter(Context context, int resource)
	{
		super(context, resource);
		mInflater = (LayoutInflater) context
			.getSystemService(Context.LAYOUT_INFLATER_SERVICE);
		resourceId = resource;
	}

	/** fixed size of one grid cell and of the (square) gauge inside it, in pixels */
	private int cellHeight = 0;
	private int gaugeSide = 0;

	/** set the cell geometry so every gauge is a full circle and rows never overlap */
	void setCellSize(int cellHeight, int gaugeSide)
	{
		this.cellHeight = cellHeight;
		this.gaugeSide = gaugeSide;
	}

	/** gauge layouts: 0 = chrome needle, 1 = blue ring, 2 = red */
	private static final int[] STYLE_LAYOUTS =
		{R.layout.obd_gauge, R.layout.obd_gauge_ring, R.layout.obd_gauge_red};

	@Override
	public int getViewTypeCount()
	{
		return STYLE_LAYOUTS.length;
	}

	@Override
	public int getItemViewType(int position)
	{
		return styleOf(getItem(position));
	}

	/** choose the gauge style by the unit of the measurement */
	private static int styleOf(EcuDataPv pv)
	{
		if (pv == null) return 1;
		String units = String.valueOf(pv.getUnits()).toLowerCase(Locale.ROOT);
		if (units.contains("km/h") || units.contains("mph") || units.contains("\u00b0"))
		{
			return 0;
		}
		if (units.equals("v") || units.contains("l/h") || units.contains("/hr") || units.contains("gph"))
		{
			return 2;
		}
		return 1;
	}

	/* (non-Javadoc)
	 * @see android.widget.ArrayAdapter#getView(int, android.view.View, android.view.ViewGroup)
	 */
	@Override
	public View getView(int position, View convertView, ViewGroup parent)
	{
		ViewHolder holder;
		EcuDataPv currPv = getItem(position);
		int pid = Objects.requireNonNull(currPv).getAsInt(EcuDataPv.FID_PID);

		// if no recycled convertView delivered, then create a new one
		if (convertView == null)
		{
			convertView = mInflater.inflate(STYLE_LAYOUTS[styleOf(currPv)], parent, false);

			holder = new ViewHolder();
			// get all views into view holder
			holder.gauge = convertView.findViewById(R.id.chart);
			holder.tvDescr = convertView.findViewById(R.id.label);

			// remember this view holder
			convertView.setTag(holder);
		}
		else
		{
			// recall previous holder
			holder = (ViewHolder)convertView.getTag();
		}
		// fixed cell height and square gauge (circular bezel, no overlap)
		if (cellHeight > 0 && gaugeSide > 0)
		{
			convertView.setLayoutParams(new AbsListView.LayoutParams(
				ViewGroup.LayoutParams.MATCH_PARENT, cellHeight));
			View bezel = convertView.findViewById(R.id.bezel);
			if (bezel != null)
			{
				LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(gaugeSide, gaugeSide);
				lp.gravity = android.view.Gravity.CENTER_HORIZONTAL;
				bezel.setLayoutParams(lp);
			}
		}
		// Get display color ...
		int pidColor = ColorAdapter.getItemColor(currPv);

		// Taint background with PID color
		convertView.setBackgroundColor(android.graphics.Color.BLACK);
		// set new values for display
		holder.tvDescr.setText(String.valueOf(currPv.get(EcuDataPv.FID_DESCRIPT)));

		Object rawMin = currPv.get(EcuDataPv.FID_MIN);
		Object rawMax = currPv.get(EcuDataPv.FID_MAX);
		Number minValue = (rawMin instanceof Number) ? (Number) rawMin : null;
		Number maxValue = (rawMax instanceof Number) ? (Number) rawMax : null;
		Object rawValue = currPv.get(EcuDataPv.FID_VALUE);
		Number value = (rawValue instanceof Number) ? (Number) rawValue : Float.valueOf(0);
		String format = (String) currPv.get(EcuDataPv.FID_FORMAT);

		if (minValue == null) minValue = 0f;
		if (maxValue == null) maxValue = 255f;
		// gauge needs a valid range (min < max)
		if (maxValue.floatValue() <= minValue.floatValue()) maxValue = minValue.floatValue() + 1f;

		// Tick triangles show in PID color
		if (holder.gauge instanceof AwesomeSpeedometer)
		{
			((AwesomeSpeedometer) holder.gauge).setTrianglesColor(pidColor);
		}
		// Use PID specific units and value format
		holder.gauge.setUnit(currPv.getUnits());
		holder.gauge.setSpeedTextListener(aFloat -> String.format(format, aFloat));

		holder.gauge.setMinSpeed(minValue.floatValue());
		holder.gauge.setMaxSpeed(maxValue.floatValue());
		holder.gauge.speedTo(value.floatValue());

		return convertView;
	}
}
