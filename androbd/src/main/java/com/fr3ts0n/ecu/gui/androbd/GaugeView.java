package com.fr3ts0n.ecu.gui.androbd;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

import java.util.Locale;

/**
 * Analog gauge: metal bezel, black face, numbered scale, needle and digital readout
 */
final class GaugeView extends View
{
	/** the dial sweeps 270 degrees, starting at the lower left */
	private static final float START = 135f;
	private static final float SWEEP = 270f;

	private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Path needle = new Path();
	private final RectF rect = new RectF();

	private String title = "";
	private String units = "";
	private String format = "%.0f";
	private float min = 0f;
	private float max = 100f;
	private float step = 10f;
	private int minorTicks = 5;

	private boolean hasValue = false;
	private float value = 0f;
	/** needle position, follows the value smoothly */
	private float shown = 0f;
	private ValueAnimator animator;

	GaugeView(Context context)
	{
		super(context);
	}

	void configure(String title, String units, String format, float min, float max)
	{
		this.title = title == null ? "" : title;
		this.units = units == null ? "" : units;
		this.format = format == null ? "%.1f" : format;

		String u = this.units.toLowerCase(Locale.ROOT);
		if (u.contains("km/h") && min == 0 && max > 240)
		{
			max = 240;
			step = 20;
		}
		else if ((u.contains("/min") || u.contains("rpm")) && min == 0 && max > 8000)
		{
			max = 8000;
			step = 1000;
		}
		else
		{
			step = niceStep((max - min) / 8f);
		}
		this.min = (float) Math.floor(min / step) * step;
		this.max = (float) Math.ceil(max / step) * step;
		if (this.max <= this.min) this.max = this.min + step;
		shown = this.min;
		invalidate();
	}

	private static float niceStep(float raw)
	{
		if (!(raw > 0)) return 1f;
		double magnitude = Math.pow(10, Math.floor(Math.log10(raw)));
		double[] nice = {1, 2, 2.5, 4, 5, 10};
		for (double n : nice)
		{
			if (n * magnitude >= raw * 0.999) return (float) (n * magnitude);
		}
		return (float) (10 * magnitude);
	}

	void setValue(float newValue)
	{
		value = newValue;
		hasValue = true;
		float target = Math.max(min, Math.min(max, newValue));
		if (animator != null) animator.cancel();
		animator = ValueAnimator.ofFloat(shown, target);
		animator.setDuration(200);
		animator.addUpdateListener(a ->
		{
			shown = (Float) a.getAnimatedValue();
			invalidate();
		});
		animator.start();
		invalidate();
	}

	@Override
	protected void onDetachedFromWindow()
	{
		if (animator != null) animator.cancel();
		super.onDetachedFromWindow();
	}

	private float angleOf(float v)
	{
		return START + SWEEP * (v - min) / (max - min);
	}

	@Override
	protected void onDraw(Canvas canvas)
	{
		float size = Math.min(getWidth(), getHeight());
		if (size <= 0) return;
		float cx = getWidth() / 2f;
		float cy = getHeight() / 2f;
		float r = size / 2f;

		// metal bezel: outer ring, then a reversed inner ring for depth
		paint.setStyle(Paint.Style.FILL);
		paint.setShader(new LinearGradient(cx - r, cy - r, cx + r, cy + r,
			new int[]{0xFFF5F5F5, 0xFF8A8A8A, 0xFF3A3A3A, 0xFFBDBDBD},
			null, Shader.TileMode.CLAMP));
		canvas.drawCircle(cx, cy, r, paint);
		paint.setShader(new LinearGradient(cx - r, cy - r, cx + r, cy + r,
			0xFF222222, 0xFFD0D0D0, Shader.TileMode.CLAMP));
		canvas.drawCircle(cx, cy, r * 0.945f, paint);

		// black face
		paint.setShader(new RadialGradient(cx, cy - r * 0.3f, r * 1.2f,
			0xFF2B2B2B, 0xFF050505, Shader.TileMode.CLAMP));
		canvas.drawCircle(cx, cy, r * 0.91f, paint);
		paint.setShader(null);

		drawScale(canvas, cx, cy, r);
		drawTexts(canvas, cx, cy, r);
		drawNeedle(canvas, cx, cy, r);
	}

	private void drawScale(Canvas canvas, float cx, float cy, float r)
	{
		float outer = r * 0.87f;
		int majors = Math.max(1, Math.round((max - min) / step));

		paint.setStyle(Paint.Style.STROKE);
		for (int i = 0; i <= majors * minorTicks; i++)
		{
			boolean major = i % minorTicks == 0;
			double a = Math.toRadians(START + SWEEP * i / (majors * minorTicks));
			float inner = outer - r * (major ? 0.11f : 0.055f);
			paint.setColor(major ? Color.WHITE : 0xFFB0B0B0);
			paint.setStrokeWidth(r * (major ? 0.022f : 0.009f));
			canvas.drawLine(
				cx + (float) Math.cos(a) * inner, cy + (float) Math.sin(a) * inner,
				cx + (float) Math.cos(a) * outer, cy + (float) Math.sin(a) * outer, paint);
		}

		// upright numbers at the major ticks
		boolean thousands = max >= 2000;
		boolean decimals = !thousands && Math.abs(step - Math.round(step)) > 0.001f;
		paint.setStyle(Paint.Style.FILL);
		paint.setColor(Color.WHITE);
		paint.setTextAlign(Paint.Align.CENTER);
		paint.setTypeface(Typeface.DEFAULT_BOLD);
		paint.setTextSize(r * (majors > 10 ? 0.095f : 0.115f));
		for (int i = 0; i <= majors; i++)
		{
			float v = min + i * step;
			if (thousands) v /= 1000f;
			String s = (decimals || v != Math.round(v))
				? String.format(Locale.US, "%.1f", v)
				: String.valueOf(Math.round(v));
			double a = Math.toRadians(START + SWEEP * i / majors);
			canvas.drawText(s,
				cx + (float) Math.cos(a) * r * 0.64f,
				cy + (float) Math.sin(a) * r * 0.64f - (paint.ascent() + paint.descent()) / 2,
				paint);
		}
		if (thousands)
		{
			paint.setTextSize(r * 0.085f);
			paint.setColor(0xFFB0B0B0);
			canvas.drawText("x1000", cx, cy + r * 0.20f, paint);
		}
	}

	private void drawTexts(Canvas canvas, float cx, float cy, float r)
	{
		paint.setStyle(Paint.Style.FILL);
		paint.setTextAlign(Paint.Align.CENTER);

		// name of the measurement, up to two lines in the upper half
		paint.setTypeface(Typeface.DEFAULT);
		paint.setColor(0xFFD6D6D6);
		paint.setTextSize(r * 0.085f);
		float width = r * 0.78f;
		String first = title;
		String second = "";
		if (paint.measureText(title) > width)
		{
			int cut = paint.breakText(title, true, width, null);
			int space = title.lastIndexOf(' ', cut);
			if (space > 0) cut = space;
			first = title.substring(0, cut).trim();
			second = title.substring(cut).trim();
			if (paint.measureText(second) > width)
			{
				int n = paint.breakText(second, true, width - paint.measureText("\u2026"), null);
				second = second.substring(0, n).trim() + "\u2026";
			}
		}
		canvas.drawText(first, cx, cy - r * 0.30f, paint);
		if (!second.isEmpty()) canvas.drawText(second, cx, cy - r * 0.20f, paint);

		// digital readout at the bottom, between the ends of the scale
		rect.set(cx - r * 0.27f, cy + r * 0.40f, cx + r * 0.27f, cy + r * 0.62f);
		paint.setColor(0xFF000000);
		canvas.drawRoundRect(rect, r * 0.04f, r * 0.04f, paint);
		paint.setStyle(Paint.Style.STROKE);
		paint.setStrokeWidth(r * 0.008f);
		paint.setColor(0xFF6A6A6A);
		canvas.drawRoundRect(rect, r * 0.04f, r * 0.04f, paint);

		paint.setStyle(Paint.Style.FILL);
		paint.setColor(Color.WHITE);
		paint.setTypeface(Typeface.DEFAULT_BOLD);
		paint.setTextSize(r * 0.17f);
		canvas.drawText(formatted(), cx, cy + r * 0.575f, paint);

		paint.setTypeface(Typeface.DEFAULT);
		paint.setColor(0xFFBDBDBD);
		paint.setTextSize(r * 0.10f);
		canvas.drawText(units, cx, cy + r * 0.76f, paint);
	}

	private String formatted()
	{
		if (!hasValue) return "--";
		try
		{
			return String.format(format, value);
		}
		catch (java.util.IllegalFormatException e)
		{
			return String.valueOf(value);
		}
	}

	private void drawNeedle(Canvas canvas, float cx, float cy, float r)
	{
		canvas.save();
		canvas.rotate(angleOf(shown), cx, cy);
		needle.reset();
		needle.moveTo(cx - r * 0.16f, cy - r * 0.035f);
		needle.lineTo(cx + r * 0.80f, cy - r * 0.008f);
		needle.lineTo(cx + r * 0.80f, cy + r * 0.008f);
		needle.lineTo(cx - r * 0.16f, cy + r * 0.035f);
		needle.close();
		paint.setStyle(Paint.Style.FILL);
		paint.setColor(0xFFFF2D1F);
		paint.setShadowLayer(r * 0.03f, 0, 0, 0x99FF2D1F);
		canvas.drawPath(needle, paint);
		paint.clearShadowLayer();
		canvas.restore();

		// center hub
		paint.setShader(new LinearGradient(cx - r * 0.1f, cy - r * 0.1f, cx + r * 0.1f, cy + r * 0.1f,
			0xFFEEEEEE, 0xFF333333, Shader.TileMode.CLAMP));
		canvas.drawCircle(cx, cy, r * 0.10f, paint);
		paint.setShader(null);
		paint.setColor(0xFF151515);
		canvas.drawCircle(cx, cy, r * 0.06f, paint);
	}
}
