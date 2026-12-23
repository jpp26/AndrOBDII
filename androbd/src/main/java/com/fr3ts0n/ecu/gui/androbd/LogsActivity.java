package com.fr3ts0n.ecu.gui.androbd;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.FileProvider;

import com.fr3ts0n.ecu.EcuDataPv;
import com.fr3ts0n.ecu.prot.obd.ElmMessageLog;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Logs: live graphs, recorded files and the messages exchanged with the adapter
 */
public class LogsActivity extends AppCompatActivity
{
	static final String PREF_LOGS = "jpp_logs_items";

	private final Handler handler = new Handler(Looper.getMainLooper());
	private FrameLayout content;
	private final TextView[] tabs = new TextView[3];
	private int tab = 0;
	private Runnable refresher;

	@Override
	protected void onCreate(Bundle savedInstanceState)
	{
		super.onCreate(savedInstanceState);
		if (MainActivity.prefs.getBoolean("keep_screen_on", true))
		{
			getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
		}
		setTitle(R.string.jpp_logs);
		LinearLayout root = new LinearLayout(this);
		root.setOrientation(LinearLayout.VERTICAL);
		root.setBackgroundColor(0xFF2E2E2E);

		content = new FrameLayout(this);
		root.addView(content, new LinearLayout.LayoutParams(
			ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

		LinearLayout bar = new LinearLayout(this);
		bar.setBackgroundColor(0xFF1E1E1E);
		int[] labels = {R.string.jpp_logs_tab_graphs, R.string.jpp_logs_tab_files, R.string.jpp_logs_tab_messages};
		for (int i = 0; i < tabs.length; i++)
		{
			final int index = i;
			TextView t = new TextView(this);
			t.setText(labels[i]);
			t.setGravity(Gravity.CENTER);
			t.setTextSize(13);
			t.setTypeface(Typeface.DEFAULT_BOLD);
			t.setPadding(8, 36, 8, 36);
			t.setClickable(true);
			t.setOnClickListener(v -> show(index));
			tabs[i] = t;
			bar.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		}
		root.addView(bar);
		setContentView(root);
		show(0);
	}

	@Override
	protected void onResume()
	{
		super.onResume();
		show(tab);
	}

	@Override
	protected void onPause()
	{
		if (refresher != null) handler.removeCallbacks(refresher);
		super.onPause();
	}

	private void show(int index)
	{
		tab = index;
		if (refresher != null) handler.removeCallbacks(refresher);
		refresher = null;
		content.removeAllViews();
		for (int i = 0; i < tabs.length; i++)
		{
			tabs[i].setTextColor(i == index ? 0xFF4FA3FF : 0xFFBDBDBD);
		}
		switch (index)
		{
			case 0:
				content.addView(buildGraphs());
				break;
			case 1:
				content.addView(buildFiles());
				break;
			default:
				content.addView(buildMessages());
				break;
		}
	}

	private Button button(int text, View.OnClickListener l)
	{
		Button b = new Button(this);
		b.setText(text);
		b.setOnClickListener(l);
		return b;
	}

	// ---------------------------------------------------------------- graphs

	private View buildGraphs()
	{
		LinearLayout box = new LinearLayout(this);
		box.setOrientation(LinearLayout.VERTICAL);
		box.setPadding(32, 32, 32, 32);

		final TextView status = new TextView(this);
		status.setTextColor(Color.WHITE);
		status.setTextSize(15);
		status.setPadding(0, 0, 0, 24);
		box.addView(status);

		final Button record = button(R.string.jpp_logs_record, null);
		record.setOnClickListener(v ->
		{
			LogRecorder rec = LogRecorder.get();
			if (rec.isRecording())
			{
				rec.stop();
			} else
			{
				ArrayList<String> items = DashboardEditor.getItems(PREF_LOGS, DashboardEditor.DEFAULT);
				if (!JppLocation.hasPermission(this))
				{
					ActivityCompat.requestPermissions(this,
						new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 51);
				}
				if (!rec.start(this, items))
				{
					Toast.makeText(this, R.string.jpp_logs_none_selected, Toast.LENGTH_LONG).show();
				}
			}
			updateGraphStatus(status, record);
		});

		box.addView(button(R.string.jpp_logs_select, v ->
			DashboardEditor.show(this, PREF_LOGS, DashboardEditor.DEFAULT, R.string.jpp_logs, null)));
		box.addView(record);
		box.addView(button(R.string.jpp_logs_chart, v -> openChart()));

		updateGraphStatus(status, record);
		refresher = new Runnable()
		{
			@Override
			public void run()
			{
				updateGraphStatus(status, record);
				handler.postDelayed(this, 1000);
			}
		};
		handler.postDelayed(refresher, 1000);
		return box;
	}

	private void updateGraphStatus(TextView status, Button record)
	{
		LogRecorder rec = LogRecorder.get();
		status.setText(rec.isRecording()
			? getString(R.string.jpp_logs_status_rec, rec.getRows(),
			rec.getFile() != null ? rec.getFile().getName() : "")
			: getString(R.string.jpp_logs_status_idle));
		record.setText(rec.isRecording() ? R.string.jpp_logs_stop : R.string.jpp_logs_record);
	}

	/** open the live chart of the selected measurements */
	private void openChart()
	{
		ObdItemAdapter adapter = MainActivity.getPidAdapter();
		ArrayList<String> selection = DashboardEditor.getItems(PREF_LOGS, DashboardEditor.DEFAULT);
		ArrayList<Integer> found = new ArrayList<>();
		for (int i = 0; adapter != null && i < adapter.getCount(); i++)
		{
			Object item = adapter.getItem(i);
			if (item instanceof EcuDataPv
				&& selection.contains(String.valueOf(((EcuDataPv) item).get(EcuDataPv.FID_MNEMONIC))))
			{
				found.add(i);
			}
		}
		if (found.isEmpty())
		{
			Toast.makeText(this, R.string.jpp_logs_none_selected, Toast.LENGTH_LONG).show();
			return;
		}
		int[] positions = new int[found.size()];
		for (int i = 0; i < positions.length; i++) positions[i] = found.get(i);
		ChartActivity.setAdapter(adapter);
		Intent intent = new Intent(this, ChartActivity.class);
		intent.putExtra(ChartActivity.POSITIONS, positions);
		intent.putExtra(ChartActivity.LIVE_UPDATE, true);
		startActivity(intent);
	}

	// ----------------------------------------------------------------- files

	private View buildFiles()
	{
		final List<File> files = LogRecorder.list(this);
		final ArrayList<String> names = new ArrayList<>();
		for (File f : files)
		{
			names.add(f.getName() + "\n" + String.format(Locale.US, "%.1f KB", f.length() / 1024.0));
		}
		if (names.isEmpty())
		{
			TextView empty = new TextView(this);
			empty.setText(R.string.jpp_logs_empty);
			empty.setTextColor(Color.WHITE);
			empty.setPadding(32, 32, 32, 32);
			return empty;
		}
		ListView list = new ListView(this);
		list.setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, names)
		{
			@Override
			public View getView(int position, View convertView, ViewGroup parent)
			{
				TextView v = (TextView) super.getView(position, convertView, parent);
				v.setTextColor(Color.WHITE);
				return v;
			}
		});
		list.setOnItemClickListener((p, v, position, id) -> fileActions(files.get(position)));
		return list;
	}

	private void fileActions(final File file)
	{
		new AlertDialog.Builder(this)
			.setTitle(file.getName())
			.setItems(new CharSequence[]{
				getString(R.string.jpp_logs_share),
				getString(R.string.jpp_logs_on_map),
				getString(R.string.jpp_trip_delete)}, (d, which) ->
			{
				if (which == 0)
				{
					share(file);
				} else if (which == 1)
				{
					Intent intent = new Intent(this, MapsActivity.class);
					intent.putExtra(MapsActivity.EXTRA_FILE, file.getAbsolutePath());
					startActivity(intent);
				} else
				{
					//noinspection ResultOfMethodCallIgnored
					file.delete();
					show(1);
				}
			})
			.show();
	}

	private void share(File file)
	{
		try
		{
			Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".provider", file);
			Intent send = new Intent(Intent.ACTION_SEND);
			send.setType("text/csv");
			send.putExtra(Intent.EXTRA_STREAM, uri);
			send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
			startActivity(Intent.createChooser(send, file.getName()));
		} catch (IllegalArgumentException e)
		{
			Toast.makeText(this, file.getAbsolutePath(), Toast.LENGTH_LONG).show();
		}
	}

	// -------------------------------------------------------------- messages

	private View buildMessages()
	{
		LinearLayout box = new LinearLayout(this);
		box.setOrientation(LinearLayout.VERTICAL);
		final TextView text = new TextView(this);
		text.setTextColor(0xFFE0E0E0);
		text.setTypeface(Typeface.MONOSPACE);
		text.setTextSize(12);
		text.setPadding(24, 16, 24, 16);
		final ScrollView scroll = new ScrollView(this);
		scroll.addView(text);
		box.addView(button(R.string.jpp_logs_clear_msgs, v ->
		{
			ElmMessageLog.clear();
			text.setText("");
		}));
		box.addView(scroll, new LinearLayout.LayoutParams(
			ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

		refresher = new Runnable()
		{
			@Override
			public void run()
			{
				List<String> all = ElmMessageLog.snapshot();
				int from = Math.max(0, all.size() - 250);
				StringBuilder sb = new StringBuilder();
				for (int i = from; i < all.size(); i++)
				{
					sb.append(all.get(i)).append('\n');
				}
				text.setText(sb);
				scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
				handler.postDelayed(this, 1000);
			}
		};
		handler.post(refresher);
		return box;
	}
}
