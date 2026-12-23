package com.fr3ts0n.ecu.gui.androbd;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONException;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * List of the recorded trips with statistics
 */
public class TripsActivity extends AppCompatActivity
{
	private final ArrayList<Trip> trips = new ArrayList<>();
	private ArrayAdapter<String> adapter;
	private final ArrayList<String> rows = new ArrayList<>();
	private TextView summary;

	@Override
	protected void onCreate(Bundle savedInstanceState)
	{
		super.onCreate(savedInstanceState);
		if (MainActivity.prefs.getBoolean("keep_screen_on", true))
		{
			getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
		}
		setTitle(R.string.jpp_trips);

		android.widget.LinearLayout root = new android.widget.LinearLayout(this);
		root.setOrientation(android.widget.LinearLayout.VERTICAL);
		root.setBackgroundColor(0xFF2E2E2E);

		summary = new TextView(this);
		summary.setTextColor(Color.WHITE);
		summary.setTextSize(15);
		summary.setPadding(32, 32, 32, 16);
		root.addView(summary);

		ListView list = new ListView(this);
		adapter = new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, rows)
		{
			@Override
			public View getView(int position, View convertView, ViewGroup parent)
			{
				TextView v = (TextView) super.getView(position, convertView, parent);
				v.setTextColor(Color.WHITE);
				return v;
			}
		};
		list.setAdapter(adapter);
		list.setOnItemClickListener((p, v, position, id) -> showDetails(trips.get(position)));
		root.addView(list, new android.widget.LinearLayout.LayoutParams(
			ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
		setContentView(root);
	}

	@Override
	protected void onResume()
	{
		super.onResume();
		reload();
	}

	private void reload()
	{
		trips.clear();
		rows.clear();
		double total = 0;
		List<File> files = Trip.list(this);
		for (File f : files)
		{
			try
			{
				Trip t = Trip.load(f);
				trips.add(t);
				total += t.distanceKm;
				rows.add(DateFormat.format("dd/MM/yyyy HH:mm", t.startMs)
					+ "   \u00b7   " + String.format(Locale.US, "%.1f km", t.distanceKm)
					+ "   \u00b7   " + duration((t.endMs - t.startMs) / 1000));
			} catch (IOException | JSONException ignored)
			{
			}
		}
		StringBuilder sb = new StringBuilder();
		if (TripRecorder.get().isRecording())
		{
			sb.append(getString(R.string.jpp_trip_recording)).append('\n');
		}
		sb.append(trips.isEmpty()
			? getString(R.string.jpp_trips_empty)
			: getString(R.string.jpp_trips_summary, trips.size(), total));
		summary.setText(sb);
		adapter.notifyDataSetChanged();
	}

	static String duration(long seconds)
	{
		long h = seconds / 3600;
		long m = (seconds % 3600) / 60;
		long s = seconds % 60;
		return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, s)
			: String.format(Locale.US, "%02d:%02d", m, s);
	}

	private void showDetails(final Trip t)
	{
		long total = (t.endMs - t.startMs) / 1000;
		String text = getString(R.string.jpp_trip_stats, t.distanceKm, duration(total), t.avgKmh,
			t.maxKmh, duration(t.movingSec), duration(t.idleSec), t.harshAccel, t.harshBrake);
		new AlertDialog.Builder(this)
			.setTitle(DateFormat.format("dd/MM/yyyy HH:mm", t.startMs))
			.setMessage(text)
			.setPositiveButton(R.string.jpp_trip_map, (d, w) ->
			{
				Intent intent = new Intent(this, MapsActivity.class);
				intent.putExtra(MapsActivity.EXTRA_FILE, t.file.getAbsolutePath());
				startActivity(intent);
			})
			.setNegativeButton(R.string.jpp_trip_delete, (d, w) ->
				new AlertDialog.Builder(this)
					.setMessage(R.string.jpp_delete_confirm)
					.setPositiveButton(android.R.string.ok, (d2, w2) ->
					{
						//noinspection ResultOfMethodCallIgnored
						t.file.delete();
						reload();
					})
					.setNegativeButton(android.R.string.cancel, null)
					.show())
			.setNeutralButton(R.string.jpp_close, null)
			.show();
	}
}
