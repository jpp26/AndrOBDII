package com.fr3ts0n.ecu.gui.androbd;

import com.fr3ts0n.ecu.prot.obd.ObdProt;

import java.util.Set;

/**
 * Limit / release the PIDs requested from the vehicle
 */
final class ObdProtHelper
{
	private ObdProtHelper()
	{
	}

	static void limitTo(Set<Integer> pids)
	{
		ObdProt.resetFixedPid();
		MainActivity.setFixedPids(pids);
	}

	static void unlimit()
	{
		ObdProt.resetFixedPid();
	}
}
