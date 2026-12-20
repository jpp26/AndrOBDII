package com.fr3ts0n.ecu.prot.obd;

import java.util.ArrayList;
import java.util.List;

/**
 * Ring buffer of the messages exchanged with the ELM adapter (TX / RX)
 */
public final class ElmMessageLog
{
	/** receiver of every raw message */
	public interface Listener
	{
		void onMessage(boolean transmitted, String message);
	}

	private static final int MAX_MESSAGES = 400;
	private static final ArrayList<String> messages = new ArrayList<>();
	private static final ArrayList<Listener> listeners = new ArrayList<>();

	private ElmMessageLog()
	{
	}

	/** record one message */
	public static void add(boolean transmitted, String message)
	{
		if (message == null) return;
		String text = message.trim();
		if (text.isEmpty()) return;
		Listener[] copy;
		synchronized (messages)
		{
			messages.add((transmitted ? "TX> " : "RX< ") + text);
			while (messages.size() > MAX_MESSAGES)
			{
				messages.remove(0);
			}
			copy = listeners.toArray(new Listener[0]);
		}
		for (Listener l : copy)
		{
			l.onMessage(transmitted, text);
		}
	}

	/** copy of the recorded messages, oldest first */
	public static List<String> snapshot()
	{
		synchronized (messages)
		{
			return new ArrayList<>(messages);
		}
	}

	public static void clear()
	{
		synchronized (messages)
		{
			messages.clear();
		}
	}

	public static void addListener(Listener listener)
	{
		synchronized (messages)
		{
			if (!listeners.contains(listener)) listeners.add(listener);
		}
	}

	public static void removeListener(Listener listener)
	{
		synchronized (messages)
		{
			listeners.remove(listener);
		}
	}
}
