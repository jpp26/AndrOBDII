package com.fr3ts0n.ecu.gui.androbd;

import android.os.Handler;
import android.os.Looper;

import com.fr3ts0n.ecu.prot.obd.ElmProt;
import com.fr3ts0n.ecu.prot.obd.ElmMessageLog;
import com.fr3ts0n.ecu.prot.obd.ObdProt;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reads the on-board monitoring test results (OBD mode 06) and shows the raw values
 */
final class Mode06Reader implements ElmMessageLog.Listener
{
	interface Callback
	{
		void onProgress(String message);

		void onFinished(List<String> lines);
	}

	private static final long WAIT_MS = 1300;
	private static final int[] RANGES = {0x00, 0x20, 0x40, 0x60, 0x80, 0xA0, 0xC0, 0xE0};

	private final Handler handler = new Handler(Looper.getMainLooper());
	private final StringBuilder rx = new StringBuilder();
	private final ArrayList<String> out = new ArrayList<>();
	private final ArrayList<Integer> mids = new ArrayList<>();
	private Callback callback;
	private int previousService;
	private int rangeIndex;
	private int midIndex;
	private boolean cancelled;

	void run(Callback cb)
	{
		callback = cb;
		cancelled = false;
		previousService = CommService.elm.getService();
		// stop the regular polling while the raw requests are made
		CommService.elm.setService(ObdProt.OBD_SVC_NONE);
		ElmMessageLog.addListener(this);
		rangeIndex = 0;
		handler.postDelayed(this::queryRange, 600);
	}

	void cancel()
	{
		cancelled = true;
		finish();
	}

	@Override
	public void onMessage(boolean transmitted, String message)
	{
		if (transmitted) return;
		synchronized (rx)
		{
			rx.append(message).append('\n');
		}
	}

	private void send(String command)
	{
		synchronized (rx)
		{
			rx.setLength(0);
		}
		CommService.elm.sendTelegram(command.toCharArray());
	}

	/** hex digits of everything received since the last request */
	private String received(boolean[] noData)
	{
		String text;
		synchronized (rx)
		{
			text = rx.toString();
		}
		String upper = text.toUpperCase(Locale.US);
		noData[0] = upper.contains("NO DATA") || upper.contains("UNABLE") || upper.contains("ERROR")
			|| upper.contains("?");
		StringBuilder hex = new StringBuilder();
		for (String line : text.split("\n"))
		{
			String l = line.trim().toUpperCase(Locale.US);
			// multi-frame index "0:" and length lines
			int colon = l.indexOf(':');
			if (colon >= 0 && colon <= 2) l = l.substring(colon + 1);
			l = l.replace(" ", "");
			if (l.length() == 3 || !l.matches("[0-9A-F]+")) continue;
			hex.append(l);
		}
		return hex.toString();
	}

	private void queryRange()
	{
		if (cancelled) return;
		if (rangeIndex >= RANGES.length)
		{
			startTests();
			return;
		}
		final int mid = RANGES[rangeIndex];
		callback.onProgress(String.format(Locale.US, "06 %02X", mid));
		send(String.format(Locale.US, "06%02X", mid));
		handler.postDelayed(() ->
		{
			boolean[] noData = new boolean[1];
			String hex = received(noData);
			String key = String.format(Locale.US, "46%02X", mid);
			int pos = hex.indexOf(key);
			if (noData[0] || pos < 0 || hex.length() < pos + 4 + 8)
			{
				if (mid == 0x00) out.add(null);
				startTests();
				return;
			}
			long mask = Long.parseLong(hex.substring(pos + 4, pos + 12), 16);
			for (int bit = 0; bit < 31; bit++)
			{
				if ((mask & (1L << (31 - bit))) != 0)
				{
					mids.add(mid + bit + 1);
				}
			}
			if ((mask & 1L) != 0)
			{
				rangeIndex++;
				queryRange();
			} else
			{
				startTests();
			}
		}, WAIT_MS);
	}

	private void startTests()
	{
		if (cancelled) return;
		if (mids.isEmpty())
		{
			out.clear();
			finish();
			return;
		}
		midIndex = 0;
		queryTest();
	}

	private void queryTest()
	{
		if (cancelled) return;
		if (midIndex >= mids.size() || midIndex >= 40)
		{
			finish();
			return;
		}
		final int mid = mids.get(midIndex);
		callback.onProgress(String.format(Locale.US, "06 %02X (%d/%d)", mid, midIndex + 1, mids.size()));
		send(String.format(Locale.US, "06%02X", mid));
		handler.postDelayed(() ->
		{
			boolean[] noData = new boolean[1];
			String hex = received(noData);
			String key = String.format(Locale.US, "46%02X", mid);
			int pos = hex.indexOf(key);
			if (!noData[0] && pos >= 0)
			{
				int i = pos + 4;
				while (i + 18 <= hex.length())
				{
					int tid = Integer.parseInt(hex.substring(i, i + 2), 16);
					int value = Integer.parseInt(hex.substring(i + 4, i + 8), 16);
					int min = Integer.parseInt(hex.substring(i + 8, i + 12), 16);
					int max = Integer.parseInt(hex.substring(i + 12, i + 16), 16);
					boolean ok = value >= min && value <= max;
					out.add(String.format(Locale.US, "%s MID %02X / TID %02X: %d  [%d \u2013 %d]",
						ok ? "\u2713" : "\u2717", mid, tid, value, min, max));
					i += 18;
				}
			}
			midIndex++;
			queryTest();
		}, WAIT_MS);
	}

	private void finish()
	{
		handler.removeCallbacksAndMessages(null);
		ElmMessageLog.removeListener(this);
		// back to the previous polling service
		CommService.elm.setService(previousService);
		if (!cancelled && callback != null)
		{
			ArrayList<String> lines = new ArrayList<>();
			for (String s : out)
			{
				if (s != null) lines.add(s);
			}
			callback.onFinished(lines);
		}
	}
}
