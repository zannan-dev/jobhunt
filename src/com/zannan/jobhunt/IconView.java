package com.zannan.jobhunt;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Stroke icons drawn natively on a 24x24 grid, matching the web app's SVGs. */
public class IconView extends View {
    private final String name;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public IconView(Context context, String name, int color, float strokeWidthDp) {
        super(context);
        this.name = name;
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(strokeWidthDp
                * context.getResources().getDisplayMetrics().density);
    }

    public void setIconColor(int color) {
        paint.setColor(color);
        invalidate();
    }

    private float s;
    private Canvas canvas;

    private float x(float v) { return v * s; }

    private void line(float x1, float y1, float x2, float y2) {
        canvas.drawLine(x(x1), x(y1), x(x2), x(y2), paint);
    }

    private void poly(float... pts) {
        Path path = new Path();
        path.moveTo(x(pts[0]), x(pts[1]));
        for (int i = 2; i < pts.length; i += 2) {
            path.lineTo(x(pts[i]), x(pts[i + 1]));
        }
        canvas.drawPath(path, paint);
    }

    private void circle(float cx, float cy, float r) {
        canvas.drawCircle(x(cx), x(cy), x(r), paint);
    }

    private void dot(float cx, float cy) {
        Paint fill = new Paint(paint);
        fill.setStyle(Paint.Style.FILL);
        canvas.drawCircle(x(cx), x(cy), paint.getStrokeWidth() * 0.55f, fill);
    }

    private void rect(float l, float t, float r, float b, float radius) {
        canvas.drawRoundRect(new RectF(x(l), x(t), x(r), x(b)),
                x(radius), x(radius), paint);
    }

    private void arc(float l, float t, float r, float b, float start, float sweep) {
        canvas.drawArc(new RectF(x(l), x(t), x(r), x(b)), start, sweep, false, paint);
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        canvas = c;
        s = Math.min(getWidth(), getHeight()) / 24f;

        if (name.equals("search")) {
            circle(11, 11, 7);
            line(16.5f, 16.5f, 21, 21);
        } else if (name.equals("x")) {
            line(6, 6, 18, 18); line(18, 6, 6, 18);
        } else if (name.equals("clock")) {
            circle(12, 12, 9);
            poly(12, 7, 12, 12, 15.5f, 14);
        } else if (name.equals("plus")) {
            line(12, 5, 12, 19); line(5, 12, 19, 12);
        } else if (name.equals("edit")) {
            poly(12, 20, 20, 20);
            Path path = new Path();
            path.moveTo(x(16.5f), x(3.5f));
            path.lineTo(x(20.5f), x(7.5f));
            path.lineTo(x(8), x(20));
            path.lineTo(x(3.5f), x(21));
            path.lineTo(x(4.5f), x(16.5f));
            path.close();
            canvas.drawPath(path, paint);
        } else if (name.equals("trash")) {
            line(3, 6, 21, 6);
            poly(8, 6, 8, 4, 16, 4, 16, 6);
            poly(5, 6, 6, 20, 7, 21, 17, 21, 18, 20, 19, 6);
            line(10, 11, 10, 17); line(14, 11, 14, 17);
        } else if (name.equals("check")) {
            poly(4, 12.5f, 9.5f, 18, 20, 6.5f);
        } else if (name.equals("phone")) {
            Path path = new Path();
            path.moveTo(x(5), x(3));
            path.lineTo(x(9), x(3));
            path.lineTo(x(11), x(8));
            path.lineTo(x(8.5f), x(10.5f));
            path.quadTo(x(10), x(14), x(13.5f), x(15.5f));
            path.lineTo(x(16), x(13));
            path.lineTo(x(21), x(15));
            path.lineTo(x(21), x(19));
            path.quadTo(x(21), x(21), x(19), x(21));
            path.quadTo(x(7), x(20), x(4), x(8));
            path.quadTo(x(3.4f), x(4.5f), x(5), x(3));
            path.close();
            canvas.drawPath(path, paint);
        } else if (name.equals("chat")) {
            // WhatsApp-style bubble with tail
            Path bubble = new Path();
            bubble.arcTo(new RectF(x(3.2f), x(2.4f), x(20.8f), x(20f)), 125, 292);
            bubble.lineTo(x(2.8f), x(21.4f));
            bubble.lineTo(x(7.2f), x(18.2f));
            canvas.drawPath(bubble, paint);
            // Phone handset inside the bubble
            Path phone = new Path();
            phone.moveTo(x(8.9f), x(7.1f));
            phone.lineTo(x(10.3f), x(7.1f));
            phone.lineTo(x(11.1f), x(9.6f));
            phone.lineTo(x(10f), x(10.7f));
            phone.quadTo(x(11.1f), x(12.7f), x(13.1f), x(13.8f));
            phone.lineTo(x(14.2f), x(12.7f));
            phone.lineTo(x(16.7f), x(13.5f));
            phone.lineTo(x(16.7f), x(14.9f));
            phone.quadTo(x(16.7f), x(15.9f), x(15.7f), x(15.8f));
            phone.quadTo(x(10.1f), x(15.1f), x(8.5f), x(9.6f));
            phone.quadTo(x(8.2f), x(7.6f), x(8.9f), x(7.1f));
            phone.close();
            Paint fill = new Paint(paint);
            fill.setStyle(Paint.Style.FILL);
            canvas.drawPath(phone, fill);
        } else if (name.equals("link")) {
            poly(14, 4, 20, 4, 20, 10);
            line(20, 4, 11, 13);
            poly(19, 14, 19, 20, 5, 20, 5, 6, 10, 6);
        } else if (name.equals("pin")) {
            Path path = new Path();
            path.moveTo(x(12), x(21.5f));
            path.quadTo(x(5), x(15), x(5), x(10));
            path.arcTo(new RectF(x(5), x(3), x(19), x(17)), 180, 180);
            path.quadTo(x(19), x(15), x(12), x(21.5f));
            canvas.drawPath(path, paint);
            circle(12, 10, 3);
        } else if (name.equals("user")) {
            circle(12, 8, 4);
            arc(4.5f, 13, 19.5f, 24, 200, 140);
        } else if (name.equals("users")) {
            circle(9, 8, 3.6f);
            arc(2.5f, 13.5f, 15.5f, 24, 200, 140);
            arc(13, 4.8f, 20.5f, 11.5f, -70, 140);
            arc(15.5f, 14.5f, 22.5f, 22, 250, 90);
        } else if (name.equals("money")) {
            rect(2, 6, 22, 18, 2);
            circle(12, 12, 2.6f);
            dot(5.5f, 12); dot(18.5f, 12);
        } else if (name.equals("note")) {
            poly(12, 20, 21, 20);
            Path path = new Path();
            path.moveTo(x(16.5f), x(3.5f));
            path.lineTo(x(20.5f), x(7.5f));
            path.lineTo(x(8), x(20));
            path.lineTo(x(3.5f), x(21));
            path.lineTo(x(4.5f), x(16.5f));
            path.close();
            canvas.drawPath(path, paint);
        } else if (name.equals("download")) {
            poly(12, 3, 12, 15);
            poly(7, 10, 12, 15, 17, 10);
            poly(4, 17, 4, 20, 5, 21, 19, 21, 20, 20, 20, 17);
        } else if (name.equals("upload")) {
            poly(12, 15, 12, 3);
            poly(7, 8, 12, 3, 17, 8);
            poly(4, 17, 4, 20, 5, 21, 19, 21, 20, 20, 20, 17);
        } else if (name.equals("book")) {
            poly(4, 19.5f, 4, 4.5f, 6.5f, 2.5f, 20, 2.5f, 20, 22, 6.5f, 22, 4, 19.5f);
            arc(4, 16.5f, 9, 22, 90, 180);
            line(6.5f, 16.5f, 20, 16.5f);
        } else if (name.equals("alert")) {
            poly(12, 3.5f, 21.5f, 20, 2.5f, 20, 12, 3.5f);
            line(12, 10, 12, 14.5f);
            dot(12, 17.2f);
        } else if (name.equals("chevron")) {
            poly(6, 9, 12, 15, 18, 9);
        } else if (name.equals("undo")) {
            poly(8, 6, 4, 10, 8, 14);
            arc(4, 8, 20, 22, 180, 170);
        } else if (name.equals("mail")) {
            rect(3, 5.5f, 21, 18.5f, 2);
            poly(3.5f, 7, 12, 13.5f, 20.5f, 7);
        } else if (name.equals("globe")) {
            circle(12, 12, 9);
            line(3, 12, 21, 12);
            arc(8.5f, 3, 15.5f, 21, 90, 180);
            arc(8.5f, 3, 15.5f, 21, 270, 180);
        } else if (name.equals("home")) {
            poly(3.5f, 11, 12, 3.5f, 20.5f, 11);
            poly(6, 9.5f, 6, 20.5f, 18, 20.5f, 18, 9.5f);
            poly(10, 20.5f, 10, 14.5f, 14, 14.5f, 14, 20.5f);
        } else if (name.equals("gear")) {
            circle(12, 12, 3.2f);
            for (int k = 0; k < 8; k++) {
                double angle = Math.PI * k / 4.0;
                float x1 = 12 + (float) Math.cos(angle) * 6.2f;
                float y1 = 12 + (float) Math.sin(angle) * 6.2f;
                float x2 = 12 + (float) Math.cos(angle) * 9.2f;
                float y2 = 12 + (float) Math.sin(angle) * 9.2f;
                line(x1, y1, x2, y2);
            }
            circle(12, 12, 6.2f);
        } else {
            circle(12, 12, 8);
        }
    }
}
