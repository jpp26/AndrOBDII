package com.fr3ts0n.ecu.gui.androbd;

import android.content.Context;
import android.location.Location;
import android.os.Handler;
import android.os.Looper;

import com.fr3ts0n.ecu.EcuDataItem;
import com.fr3ts0n.ecu.EcuDataItems;
import com.fr3ts0n.ecu.EcuDataPv;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/**
 * Records the selected measurements (with GPS position) into CSV files
 */
final class LogRecorder
{
	private static final LogRecorder INSTANCE = new LogRecorder();

	private final Handler handler = new Handler(Looper.getMainLooper());
	private BufferedWriter writer;
	private File file;
	private List<EcuDataItem> items = new ArrayList<>();
	private int rows;
	private boolean recording;

	private final Runnable sampler = new Runnable()
	{
		@Override
		public void run()
		{
			if (!recording) return;
			writeRow();
			handler.postDelayed(this, 1000);
		}
	};

	private LogRecorder()
	{
	}

	static LogRecorder get()
	{
		return INSTANCE;
	}

	boolean isRecording()
	{
		return recording;
	}

	int getRows()
	{
		return rows;
	}

	File getFile()
	{
		return file;
	}

	/** folder of the log files */
	static File dir(Context context)
	{
		File base = context.getExternalFilesDir(null);
		if (base == null) base = context.getFilesDir();
		File d = new File(base, "logs");
		if (!d.exists() && !d.mkdirs())
		{
			return base;
		}
		return d;
	}

	/** all log files, newest first */
	static List<File> list(Context context)
	{
		File[] files = dir(context).listFiles((d, name) -> name.endsWith(".csv"));
		List<File> result = new ArrayList<>();
		if (files == null) return result;
		Arrays.sort(files, (a, b) -> b.getName().compareTo(a.getName()));
		result.addAll(Arrays.asList(files));
		return result;
	}

	/** start recording the given measurements (mnemonics) */
	boolean start(Context context, List<String> mnemonics)
	{
		if (recording) return true;
		items = new ArrayList<>();
		HashSet<Integer> pids = new HashSet<>();
		for (String m : mnemonics)
		{
			EcuDataItem item = EcuDataItems.byMnemonic.get(m);
			if (item != null && item.pv != null)
			{
				items.add(item);
				pids.add(item.pid);
			}
		}
		if (items.isEmpty()) return false;
		JppLocation.get().start(context);
		try
		{
			String name = "log_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".csv";
			file = new File(dir(context), name);
			writer = new BufferedWriter(new FileWriter(file));
			StringBuilder header = new StringBuilder("time_ms,time,lat,lon,gps_speed_kmh");
			for (EcuDataItem item : items)
			{
				header.append(',').append(item.pv.get(EcuDataPv.FID_MNEMONIC));
			}
			writer.write(header.toString());
			writer.newLine();
		} catch (IOException e)
		{
			writer = null;
			return false;
		}
		// poll only the recorded measurements
		ObdProtHelper.limitTo(pids);
		rows = 0;
		recording = true;
		handler.postDelayed(sampler, 1000);
		return true;
	}

	void stop()
	{
		if (!recording) return;
		recording = false;
		handler.removeCallbacks(sampler);
		try
		{
			if (writer != null)
			{
				writer.flush();
				writer.close();
			}
		} catch (IOException ignored)
		{
		}
		writer = null;
		ObdProtHelper.unlimit();
	}

	private void writeRow()
	{
		if (writer == null) return;
		long now = System.currentTimeMillis();
		StringBuilder sb = new StringBuilder();
		sb.append(now).append(',')
			.append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date(now))).append(',');
		Location loc = JppLocation.get().getLast();
		if (loc != null)
		{
			sb.append(String.format(Locale.US, "%.6f,%.6f,%.1f", loc.getLatitude(), loc.getLongitude(),
				loc.hasSpeed() ? loc.getSpeed() * 3.6 : 0.0));
		} else
		{
			sb.append(",,");
		}
		for (EcuDataItem item : items)
		{
			Object v = item.pv.get(EcuDataPv.FID_VALUE);
			sb.append(',');
			if (v instanceof Number)
			{
				sb.append(String.format(Locale.US, "%.3f", ((Number) v).doubleValue()));
			}
		}
		try
		{
			writer.write(sb.toString());
			writer.newLine();
			rows++;
		} catch (IOException e)
		{
			stop();
		}
	}
}
