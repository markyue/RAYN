package com.qhwork.rayn;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

/** Read-only view of the city currently selected inside RAYN (for the companion launcher weather card).
 *  Protected by a signature-level permission so only the same-publisher launcher can read it. */
public final class PlaceProvider extends ContentProvider {
    public static final String AUTHORITY = "com.qhwork.rayn.place";
    static final String PREFS = "ray_place";

    @Override public boolean onCreate() { return true; }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        SharedPreferences p = getContext().getSharedPreferences(PREFS, 0);
        String name = p.getString("name", "");
        if (name.isEmpty()) return null;
        MatrixCursor c = new MatrixCursor(new String[]{"name", "latE1", "lonE1", "timezone"});
        c.addRow(new Object[]{name, p.getInt("latE1", 0), p.getInt("lonE1", 0), p.getString("timezone", "")});
        return c;
    }

    @Override public String getType(Uri uri) { return "vnd.android.cursor.item/vnd.com.qhwork.rayn.place"; }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) { throw new UnsupportedOperationException(); }
}
