package com.fr3ts0n.ecu.gui.androbd;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Looper;

import androidx.core.content.ContextCompat;

import java.util.ArrayList;

/**
 * GPS position source shared by trips, logs and the map
 */
final class JppLocation implements LocationListener
{
	interface Callback
	{
		void onLocation(Location location);
	}

	private static final JppLocation INSTANCE = new JppLocation();

	private final ArrayList<Callback> callbacks = new ArrayList<>();
	private LocationManager manager;
	private Location last;
	private boolean running;

	private JppLocation()
	{
	}

	static JppLocation get()
	{
		return INSTANCE;
	}

	static boolean hasPermission(Context context)
	{
		return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
			== PackageManager.PERMISSION_GRANTED;
	}

	/** start GPS updates (needs the location permission) */
	@SuppressLint("MissingPermission")
	synchronized void start(Context context)
	{
		if (running || !hasPermission(context)) return;
		manager = (LocationManager) context.getApplicationContext()
			.getSystemService(Context.LOCATION_SERVICE);
		if (manager == null) return;
		try
		{
			manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this,
				Looper.getMainLooper());
			running = true;
			Location known = manager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
			if (known != null && last == null) last = known;
		} catch (SecurityException | IllegalArgumentException e)
		{
			running = false;
		}
	}

	synchronized void stop()
	{
		if (!running || manager == null) return;
		try
		{
			manager.removeUpdates(this);
		} catch (SecurityException ignored)
		{
		}
		running = false;
	}

	synchronized Location getLast()
	{
		return last;
	}

	synchronized void addCallback(Callback callback)
	{
		if (!callbacks.contains(callback)) callbacks.add(callback);
	}

	synchronized void removeCallback(Callback callback)
	{
		callbacks.remove(callback);
	}

	@Override
	public void onLocationChanged(Location location)
	{
		Callback[] copy;
		synchronized (this)
		{
			last = location;
			copy = callbacks.toArray(new Callback[0]);
		}
		for (Callback c : copy)
		{
			c.onLocation(location);
		}
	}

	@Override
	public void onStatusChanged(String provider, int status, Bundle extras)
	{
	}

	@Override
	public void onProviderEnabled(String provider)
	{
	}

	@Override
	public void onProviderDisabled(String provider)
	{
	}
}
