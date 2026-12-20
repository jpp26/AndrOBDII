package com.fr3ts0n.ecu.gui.androbd;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;

/**
 * A route on the map: positions plus values that can colour the path
 */
final class RouteData
{
	/** names of the value columns */
	String[] columns = new String[0];
	/** each row: latitude, longitude, value 1, value 2 ... */
	final ArrayList<double[]> rows = new ArrayList<>();

	/** load a log file recorded by the logs screen (CSV with lat / lon columns) */
	static RouteData fromCsv(File file) throws IOException
	{
		RouteData route = new RouteData();
		try (BufferedReader reader = new BufferedReader(new FileReader(file)))
		{
			String header = reader.readLine();
			if (header == null) return route;
			String[] names = header.split(",", -1);
			int latIdx = -1;
			int lonIdx = -1;
			ArrayList<Integer> valueIdx = new ArrayList<>();
			ArrayList<String> valueNames = new ArrayList<>();
			for (int i = 0; i < names.length; i++)
			{
				String n = names[i].trim();
				if (n.equals("lat")) latIdx = i;
				else if (n.equals("lon")) lonIdx = i;
				else if (!n.equals("time_ms") && !n.equals("time"))
				{
					valueIdx.add(i);
					valueNames.add(n);
				}
			}
			if (latIdx < 0 || lonIdx < 0) return route;
			route.columns = valueNames.toArray(new String[0]);
			String line;
			while ((line = reader.readLine()) != null)
			{
				String[] f = line.split(",", -1);
				if (f.length <= Math.max(latIdx, lonIdx)) continue;
				double lat = parse(f[latIdx]);
				double lon = parse(f[lonIdx]);
				if (Double.isNaN(lat) || Double.isNaN(lon)) continue;
				double[] row = new double[2 + valueIdx.size()];
				row[0] = lat;
				row[1] = lon;
				for (int i = 0; i < valueIdx.size(); i++)
				{
					int idx = valueIdx.get(i);
					row[2 + i] = idx < f.length ? parse(f[idx]) : Double.NaN;
				}
				route.rows.add(row);
			}
		}
		return route;
	}

	private static double parse(String s)
	{
		try
		{
			return Double.parseDouble(s.trim());
		} catch (NumberFormatException e)
		{
			return Double.NaN;
		}
	}
}
