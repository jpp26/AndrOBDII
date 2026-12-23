package com.fr3ts0n.ecu.gui.androbd;

import android.Manifest;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.location.Location;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;

import org.json.JSONException;
import org.osmdroid.config.Configuration;
import org.osmdroid.tileprovider.tilesource.TileSourceFactory;
import org.osmdroid.util.BoundingBox;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.Marker;
import org.osmdroid.views.overlay.Polyline;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Map with the route coloured by a measurement, the live position and the parked car
 */
public class MapsActivity extends AppCompatActivity implements JppLocation.Callback
{
	/** path of a trip (.json) or log (.csv) to be shown */
	public static final String EXTRA_FILE = "FILE";
	private static final int REQUEST_LOCATION = 41;
	private static final int BUCKETS = 12;

	private MapView map;
	private RouteData route;
	private boolean live;
	private boolean zoomed;
	private int colorColumn = 0;
	private TextView btnColor;
	private final ArrayList<org.osmdroid.views.overlay.Overlay> routeOverlays = new ArrayList<>();
	private Marker meMarker;
	private Marker parkMarker;
	private final Handler handler = new Handler(Looper.getMainLooper());

	private final Runnable liveRefresh = new Runnable()
	{
		@Override
		public void run()
		{
			Trip t = TripRecorder.get().getCurrent();
			if (t != null)
			{
				route = t.toRoute();
				drawRoute();
			}
			handler.postDelayed(this, 3000);
		}
	};

	@Override
	protected void onCreate(Bundle savedInstanceState)
	{
		super.onCreate(savedInstanceState);
		if (MainActivity.prefs.getBoolean("keep_screen_on", true))
		{
			getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
		}
		setTitle(R.string.jpp_maps);
		org.osmdroid.config.IConfigurationProvider cfg = Configuration.getInstance();
		cfg.setUserAgentValue(getPackageName());
		cfg.setOsmdroidBasePath(new File(getCacheDir(), "osmdroid"));
		cfg.setOsmdroidTileCache(new File(getCacheDir(), "osmdroid/tiles"));

		RelativeLayout root = new RelativeLayout(this);
		map = new MapView(this);
		map.setTileSource(TileSourceFactory.MAPNIK);
		map.setMultiTouchControls(true);
		map.getController().setZoom(5.0);
		map.getController().setCenter(new GeoPoint(0.0, 0.0));
		root.addView(map, new RelativeLayout.LayoutParams(
			ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

		LinearLayout bar = new LinearLayout(this);
		bar.setOrientation(LinearLayout.HORIZONTAL);
		bar.setBackgroundColor(0xE02E2E2E);
		btnColor = barButton("", v -> chooseColumn());
		bar.addView(btnColor, barParams());
		bar.addView(barButton(getString(R.string.jpp_map_parked), v -> showParked()), barParams());
		bar.addView(barButton(getString(R.string.jpp_map_me), v -> centerOnMe()), barParams());
		RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(
			ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		lp.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
		root.addView(bar, lp);
		setContentView(root);

		String path = getIntent().getStringExtra(EXTRA_FILE);
		if (path != null)
		{
			loadFile(new File(path));
		} else
		{
			live = true;
			if (!JppLocation.hasPermission(this))
			{
				ActivityCompat.requestPermissions(this,
					new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, REQUEST_LOCATION);
			}
		}
		updateColorButton();
	}

	private TextView barButton(String text, View.OnClickListener listener)
	{
		TextView t = new TextView(this);
		t.setText(text);
		t.setTextColor(Color.WHITE);
		t.setTextSize(13);
		t.setGravity(android.view.Gravity.CENTER);
		t.setPadding(8, 28, 8, 28);
		t.setClickable(true);
		t.setOnClickListener(listener);
		return t;
	}

	private LinearLayout.LayoutParams barParams()
	{
		return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
	}

	private void loadFile(File file)
	{
		try
		{
			if (file.getName().endsWith(".json"))
			{
				route = Trip.load(file).toRoute();
			} else
			{
				route = RouteData.fromCsv(file);
			}
		} catch (IOException | JSONException e)
		{
			route = null;
		}
		if (route == null || route.rows.isEmpty())
		{
			Toast.makeText(this, R.string.jpp_map_no_route, Toast.LENGTH_LONG).show();
			return;
		}
		drawRoute();
	}

	@Override
	protected void onResume()
	{
		super.onResume();
		map.onResume();
		if (live)
		{
			JppLocation.get().start(this);
			JppLocation.get().addCallback(this);
			handler.post(liveRefresh);
			Location last = JppLocation.get().getLast();
			if (last != null) onLocation(last);
		}
	}

	@Override
	protected void onPause()
	{
		handler.removeCallbacks(liveRefresh);
		JppLocation.get().removeCallback(this);
		if (live && !TripRecorder.get().isRecording())
		{
			JppLocation.get().stop();
		}
		map.onPause();
		super.onPause();
	}

	@Override
	public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults)
	{
		super.onRequestPermissionsResult(requestCode, permissions, grantResults);
		if (requestCode == REQUEST_LOCATION && JppLocation.hasPermission(this) && live)
		{
			JppLocation.get().start(this);
			JppLocation.get().addCallback(this);
		} else if (requestCode == REQUEST_LOCATION)
		{
			Toast.makeText(this, R.string.jpp_map_need_gps, Toast.LENGTH_LONG).show();
		}
	}

	@Override
	public void onLocation(Location location)
	{
		GeoPoint p = new GeoPoint(location.getLatitude(), location.getLongitude());
		if (meMarker == null)
		{
			meMarker = new Marker(map);
			meMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
			meMarker.setTitle(getString(R.string.jpp_map_me));
			map.getOverlays().add(meMarker);
		}
		meMarker.setPosition(p);
		if (!zoomed)
		{
			zoomed = true;
			map.getController().setZoom(16.0);
			map.getController().setCenter(p);
		}
		map.invalidate();
	}

	private void centerOnMe()
	{
		Location last = JppLocation.get().getLast();
		if (last == null)
		{
			Toast.makeText(this, R.string.jpp_map_need_gps, Toast.LENGTH_SHORT).show();
			return;
		}
		map.getController().animateTo(new GeoPoint(last.getLatitude(), last.getLongitude()));
	}

	private void updateColorButton()
	{
		String name = (route != null && route.columns.length > 0)
			? route.columns[Math.min(colorColumn, route.columns.length - 1)]
			: "-";
		btnColor.setText(getString(R.string.jpp_map_color, name));
	}

	private void chooseColumn()
	{
		if (route == null || route.columns.length == 0) return;
		new AlertDialog.Builder(this)
			.setTitle(R.string.jpp_map_color_title)
			.setItems(route.columns, (d, which) ->
			{
				colorColumn = which;
				updateColorButton();
				drawRoute();
			})
			.show();
	}

	/** draw the route in colours from green (low) to red (high) */
	private void drawRoute()
	{
		for (org.osmdroid.views.overlay.Overlay o : routeOverlays)
		{
			map.getOverlays().remove(o);
		}
		routeOverlays.clear();
		updateColorButton();
		if (route == null || route.rows.size() < 2 || route.columns.length == 0)
		{
			map.invalidate();
			return;
		}
		int col = 2 + Math.min(colorColumn, route.columns.length - 1);
		double min = Double.MAX_VALUE;
		double max = -Double.MAX_VALUE;
		for (double[] r : route.rows)
		{
			double v = r[col];
			if (Double.isNaN(v)) continue;
			min = Math.min(min, v);
			max = Math.max(max, v);
		}
		if (min > max)
		{
			min = 0;
			max = 1;
		}
		double span = Math.max(1e-9, max - min);

		ArrayList<GeoPoint> all = new ArrayList<>();
		List<GeoPoint> segment = new ArrayList<>();
		int segBucket = -1;
		for (int i = 0; i < route.rows.size(); i++)
		{
			double[] r = route.rows.get(i);
			GeoPoint gp = new GeoPoint(r[0], r[1]);
			all.add(gp);
			double v = Double.isNaN(r[col]) ? min : r[col];
			int bucket = (int) Math.min(BUCKETS - 1, Math.floor((v - min) / span * BUCKETS));
			if (segBucket != -1 && bucket != segBucket && !segment.isEmpty())
			{
				// close the current coloured piece at this point so the path stays continuous
				segment.add(gp);
				addPolyline(segment, segBucket);
				segment = new ArrayList<>();
			}
			segment.add(gp);
			segBucket = bucket;
		}
		if (segment.size() > 1) addPolyline(segment, segBucket);

		if (!zoomed && all.size() > 1)
		{
			zoomed = true;
			final BoundingBox box = BoundingBox.fromGeoPoints(all);
			map.post(() -> map.zoomToBoundingBox(box, true, 100));
		}
		map.invalidate();
	}

	private void addPolyline(List<GeoPoint> points, int bucket)
	{
		Polyline line = new Polyline();
		line.setPoints(new ArrayList<>(points));
		float hue = (1f - (float) bucket / (BUCKETS - 1)) * 120f;
		line.getOutlinePaint().setColor(Color.HSVToColor(new float[]{hue, 1f, 0.9f}));
		line.getOutlinePaint().setStrokeWidth(12f);
		routeOverlays.add(line);
		map.getOverlays().add(0, line);
	}

	/** show where the car has been parked and offer walking directions */
	private void showParked()
	{
		String lat = MainActivity.prefs.getString(TripRecorder.PREF_PARK_LAT, null);
		String lon = MainActivity.prefs.getString(TripRecorder.PREF_PARK_LON, null);
		if (lat == null || lon == null)
		{
			Toast.makeText(this, R.string.jpp_map_no_parking, Toast.LENGTH_LONG).show();
			return;
		}
		final double la;
		final double lo;
		try
		{
			la = Double.parseDouble(lat);
			lo = Double.parseDouble(lon);
		} catch (NumberFormatException e)
		{
			return;
		}
		GeoPoint p = new GeoPoint(la, lo);
		if (parkMarker == null)
		{
			parkMarker = new Marker(map);
			parkMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
			parkMarker.setTitle(getString(R.string.jpp_map_parked_title));
			map.getOverlays().add(parkMarker);
		}
		parkMarker.setPosition(p);
		map.getController().setZoom(17.0);
		map.getController().animateTo(p);
		map.invalidate();
		new AlertDialog.Builder(this)
			.setTitle(R.string.jpp_map_parked_title)
			.setPositiveButton(R.string.jpp_map_walk, (d, w) ->
			{
				try
				{
					startActivity(new Intent(Intent.ACTION_VIEW,
						Uri.parse("google.navigation:q=" + la + "," + lo + "&mode=w")));
				} catch (ActivityNotFoundException e)
				{
					try
					{
						startActivity(new Intent(Intent.ACTION_VIEW,
							Uri.parse("geo:" + la + "," + lo + "?q=" + la + "," + lo)));
					} catch (ActivityNotFoundException e2)
					{
						Toast.makeText(this, R.string.jpp_map_nav_missing, Toast.LENGTH_LONG).show();
					}
				}
			})
			.setNegativeButton(R.string.jpp_close, null)
			.show();
	}
}
