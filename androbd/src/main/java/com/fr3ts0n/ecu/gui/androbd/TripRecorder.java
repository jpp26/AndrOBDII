package com.fr3ts0n.ecu.gui.androbd;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;

import org.json.JSONException;

import java.io.IOException;

/**
 * Records the trip while the adapter is connected (GPS based)
 */
final class TripRecorder implements JppLocation.Callback
{
	private static final TripRecorder INSTANCE = new TripRecorder();
	/** harsh acceleration / braking thresholds in m/s2 */
	private static final double HARSH_ACCEL = 2.8;
	private static final double HARSH_BRAKE = -3.5;
	/** pref keys of the parking spot */
	static final String PREF_PARK_LAT = "jpp_park_lat";
	static final String PREF_PARK_LON = "jpp_park_lon";
	static final String PREF_PARK_TIME = "jpp_park_time";

	private Context appContext;
	private Trip current;
	private Location lastFix;
	private double lastSpeedMs;
	private long lastTimeMs;
	private double speedSum;
	private int speedCount;

	private TripRecorder()
	{
	}

	static TripRecorder get()
	{
		return INSTANCE;
	}

	synchronized boolean isRecording()
	{
		return current != null;
	}

	/** the trip being recorded (may be null) */
	synchronized Trip getCurrent()
	{
		return current;
	}

	synchronized void start(Context context)
	{
		appContext = context.getApplicationContext();
		JppLocation.get().start(appContext);
		if (current != null) return;
		current = new Trip();
		current.startMs = System.currentTimeMillis();
		lastFix = null;
		lastSpeedMs = 0;
		lastTimeMs = 0;
		speedSum = 0;
		speedCount = 0;
		JppLocation.get().addCallback(this);
	}

	/** stop recording, keep the trip when it is long enough and remember the parking spot */
	synchronized void stop()
	{
		JppLocation.get().removeCallback(this);
		Trip finished = current;
		current = null;
		if (appContext == null) return;
		Location last = JppLocation.get().getLast();
		if (last != null)
		{
			SharedPreferences.Editor e = MainActivity.prefs.edit();
			e.putString(PREF_PARK_LAT, String.valueOf(last.getLatitude()));
			e.putString(PREF_PARK_LON, String.valueOf(last.getLongitude()));
			e.putLong(PREF_PARK_TIME, System.currentTimeMillis());
			e.apply();
		}
		JppLocation.get().stop();
		if (finished == null || finished.distanceKm < 0.05 || finished.points.size() < 5) return;
		finished.endMs = System.currentTimeMillis();
		finished.avgKmh = speedCount > 0 ? speedSum / speedCount : 0;
		try
		{
			finished.save(appContext);
		} catch (IOException | JSONException ignored)
		{
		}
	}

	@Override
	public synchronized void onLocation(Location location)
	{
		if (current == null) return;
		if (location.hasAccuracy() && location.getAccuracy() > 50) return;
		long now = System.currentTimeMillis();
		double speedMs = location.hasSpeed() ? location.getSpeed() : 0;
		double kmh = speedMs * 3.6;
		if (lastFix != null)
		{
			double dt = (now - lastTimeMs) / 1000.0;
			if (dt <= 0) return;
			float[] result = new float[1];
			Location.distanceBetween(lastFix.getLatitude(), lastFix.getLongitude(),
				location.getLatitude(), location.getLongitude(), result);
			// ignore GPS jitter while standing
			if (kmh >= 2) current.distanceKm += result[0] / 1000.0;
			if (kmh >= 2)
			{
				current.movingSec += Math.round(dt);
				speedSum += kmh;
				speedCount++;
			} else
			{
				current.idleSec += Math.round(dt);
			}
			if (dt <= 3)
			{
				double accel = (speedMs - lastSpeedMs) / dt;
				if (accel >= HARSH_ACCEL) current.harshAccel++;
				if (accel <= HARSH_BRAKE) current.harshBrake++;
			}
		}
		if (kmh > current.maxKmh) current.maxKmh = kmh;
		current.points.add(new double[]{location.getLatitude(), location.getLongitude(), kmh, now});
		lastFix = location;
		lastSpeedMs = speedMs;
		lastTimeMs = now;
	}
}
