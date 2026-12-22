package com.fr3ts0n.ecu.gui.androbd;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/**
 * One page of the dashboard: square gauges laid out in a grid filling the screen
 */
final class GaugePage extends ViewGroup
{
	GaugePage(Context context)
	{
		super(context);
	}

	@Override
	protected void onLayout(boolean changed, int l, int t, int r, int b)
	{
		int count = getChildCount();
		if (count == 0) return;
		int width = r - l - getPaddingLeft() - getPaddingRight();
		int height = b - t - getPaddingTop() - getPaddingBottom();
		boolean landscape = width > height;

		int cols;
		int rows;
		if (landscape)
		{
			cols = Math.min(count, 3);
			rows = count > 3 ? 2 : 1;
		}
		else
		{
			cols = count <= 2 ? 1 : 2;
			rows = count <= 2 ? count : 3;
		}
		int cellW = width / cols;
		int cellH = height / rows;
		int margin = (int) (4 * getResources().getDisplayMetrics().density);
		int side = Math.max(0, Math.min(cellW, cellH) - 2 * margin);
		int spec = MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY);

		for (int i = 0; i < count; i++)
		{
			View child = getChildAt(i);
			int x = getPaddingLeft() + (i % cols) * cellW + (cellW - side) / 2;
			int y = getPaddingTop() + (i / cols) * cellH + (cellH - side) / 2;
			child.measure(spec, spec);
			child.layout(x, y, x + side, y + side);
		}
	}
}
