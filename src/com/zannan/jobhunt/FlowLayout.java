package com.zannan.jobhunt;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

import java.util.ArrayList;
import java.util.List;

/** Simple wrapping row layout, like CSS flex-wrap. */
public class FlowLayout extends ViewGroup {
    private int horizontalGap;
    private int verticalGap;

    public FlowLayout(Context context, int horizontalGap, int verticalGap) {
        super(context);
        this.horizontalGap = horizontalGap;
        this.verticalGap = verticalGap;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int maxWidth = MeasureSpec.getSize(widthMeasureSpec)
                - getPaddingLeft() - getPaddingRight();
        int x = 0;
        int y = 0;
        int rowHeight = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) continue;
            measureChild(child,
                    MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.AT_MOST),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            int w = child.getMeasuredWidth();
            int h = child.getMeasuredHeight();
            if (x > 0 && x + w > maxWidth) {
                x = 0;
                y += rowHeight + verticalGap;
                rowHeight = 0;
            }
            x += w + horizontalGap;
            rowHeight = Math.max(rowHeight, h);
        }
        int height = y + rowHeight + getPaddingTop() + getPaddingBottom();
        setMeasuredDimension(
                resolveSize(MeasureSpec.getSize(widthMeasureSpec), widthMeasureSpec),
                resolveSize(height, heightMeasureSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int maxWidth = r - l - getPaddingLeft() - getPaddingRight();
        int x = getPaddingLeft();
        int y = getPaddingTop();
        int rowHeight = 0;
        List<View> row = new ArrayList<>();
        List<Integer> rowWidths = new ArrayList<>();
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) continue;
            int w = child.getMeasuredWidth();
            int h = child.getMeasuredHeight();
            if (x > getPaddingLeft() && x - getPaddingLeft() + w > maxWidth) {
                layoutRow(row, rowWidths, getPaddingLeft(), y);
                row.clear();
                rowWidths.clear();
                x = getPaddingLeft();
                y += rowHeight + verticalGap;
                rowHeight = 0;
            }
            row.add(child);
            rowWidths.add(w);
            x += w + horizontalGap;
            rowHeight = Math.max(rowHeight, h);
        }
        layoutRow(row, rowWidths, getPaddingLeft(), y);
    }

    private void layoutRow(List<View> row, List<Integer> widths, int startX, int y) {
        int x = startX;
        for (int i = 0; i < row.size(); i++) {
            View child = row.get(i);
            int w = widths.get(i);
            int h = child.getMeasuredHeight();
            child.layout(x, y, x + w, y + h);
            x += w + horizontalGap;
        }
    }
}
