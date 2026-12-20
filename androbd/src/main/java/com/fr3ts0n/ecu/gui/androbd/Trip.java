package com.fr3ts0n.ecu.gui.androbd;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * A recorded trip with its statistics and route
 */
final class Trip
{
	long startMs;
	long endMs;
	double distanceKm;
	double maxKmh;
	double avgKmh;
	long movingSec;
	long idleSec;
	int harshAccel;
	int harshBrake;
	/** points: latitude, longitude, speed km/h, time ms */
	final ArrayList<double[]> points = new ArrayList<>();
	File file;

	static File dir(Context context)
	{
		File d = new File(context.getFilesDir(), "trips");
		if (!d.exists() && !d.mkdirs())
		{
			return context.getFilesDir();
		}
		return d;
	}

	/** all saved trips, newest first */
	static List<File> list(Context context)
	{
		File[] files = dir(context).listFiles((d, name) -> name.endsWith(".json"));
		if (files == null) return new ArrayList<>();
		Arrays.sort(files, (a, b) -> a.getName().compareTo(b.getName()));
		List<File> result = new ArrayList<>(Arrays.asList(files));
		Collections.reverse(result);
		return result;
	}

	void save(Context context) throws IOException, JSONException
	{
		JSONObject o = new JSONObject();
		o.put("start", startMs);
		o.put("end", endMs);
		o.put("distanceKm", distanceKm);
		o.put("maxKmh", maxKmh);
		o.put("avgKmh", avgKmh);
		o.put("movingSec", movingSec);
		o.put("idleSec", idleSec);
		o.put("harshAccel", harshAccel);
		o.put("harshBrake", harshBrake);
		JSONArray pts = new JSONArray();
		for (double[] p : points)
		{
			JSONArray a = new JSONArray();
			a.put(p[0]).put(p[1]).put(p[2]).put((long) p[3]);
			pts.put(a);
		}
		o.put("points", pts);
		file = new File(dir(context), "trip_" + startMs + ".json");
		try (FileOutputStream out = new FileOutputStream(file))
		{
			out.write(o.toString().getBytes(StandardCharsets.UTF_8));
		}
	}

	static Trip load(File file) throws IOException, JSONException
	{
		byte[] data = new byte[(int) file.length()];
		try (FileInputStream in = new FileInputStream(file))
		{
			int off = 0;
			while (off < data.length)
			{
				int n = in.read(data, off, data.length - off);
				if (n < 0) break;
				off += n;
			}
		}
		JSONObject o = new JSONObject(new String(data, StandardCharsets.UTF_8));
		Trip t = new Trip();
		t.file = file;
		t.startMs = o.optLong("start");
		t.endMs = o.optLong("end");
		t.distanceKm = o.optDouble("distanceKm");
		t.maxKmh = o.optDouble("maxKmh");
		t.avgKmh = o.optDouble("avgKmh");
		t.movingSec = o.optLong("movingSec");
		t.idleSec = o.optLong("idleSec");
		t.harshAccel = o.optInt("harshAccel");
		t.harshBrake = o.optInt("harshBrake");
		JSONArray pts = o.optJSONArray("points");
		if (pts != null)
		{
			for (int i = 0; i < pts.length(); i++)
			{
				JSONArray a = pts.getJSONArray(i);
				t.points.add(new double[]{a.getDouble(0), a.getDouble(1), a.getDouble(2), a.getDouble(3)});
			}
		}
		return t;
	}

	/** route for the map, coloured by speed */
	RouteData toRoute()
	{
		RouteData r = new RouteData();
		r.columns = new String[]{"speed_kmh"};
		for (double[] p : points)
		{
			r.rows.add(new double[]{p[0], p[1], p[2]});
		}
		return r;
	}
}
