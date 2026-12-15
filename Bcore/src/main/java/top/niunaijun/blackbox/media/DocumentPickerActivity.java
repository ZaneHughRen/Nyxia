package top.niunaijun.blackbox.media;

import android.app.Activity;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.Intent;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.RemoteException;
import android.util.LruCache;
import android.widget.TextView;

import java.util.UUID;

import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.entity.pm.AppPermissionStore;

/** Runs in the host process alongside BlackBoxMediaProvider. */
public final class DocumentPickerActivity extends Activity {
    private static final String PREFIX = "nyxia-selection";
    private static final String PACKAGE = "guest";
    private static final String USER = "profile";
    private static final String EMPTY = "empty";
    private static final int PICK = 1;
    private static final LruCache<String, Selection> selections = new LruCache<>(128);

    private static final class Selection {
        final String pkg;
        final int user;
        final Uri uri;

        Selection(String pkg, int user, Uri uri) {
            this.pkg = pkg;
            this.user = user;
            this.uri = uri;
        }
    }

    public static Intent forRequest(Intent intent, String pkg, int user, int requestCode) {
        if (pkg == null || requestCode < 0) return null;
        Intent source = intent;
        if (Intent.ACTION_CHOOSER.equals(intent.getAction())) {
            Object target = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (!(target instanceof Intent)) return null;
            source = (Intent) target;
        }
        String action = source.getAction();
        boolean document = Intent.ACTION_GET_CONTENT.equals(action) || Intent.ACTION_OPEN_DOCUMENT.equals(action);
        boolean image = android.provider.MediaStore.ACTION_PICK_IMAGES.equals(action)
                || (Intent.ACTION_PICK.equals(action) && ("media".equals(source.getData() == null ? null : source.getData().getAuthority())
                || (source.getType() != null && source.getType().startsWith("image/"))));
        if (!document && !image) return null;
        boolean empty = !AppPermissionStore.canReadDeviceMedia(pkg, user);
        if (!empty && !(document && pkg.startsWith("org.telegram."))) return null;
        return request(pkg, user, source, empty);
    }

    private static Intent request(String pkg, int user, Intent source, boolean empty) {
        return new Intent(BlackBoxCore.getContext(), DocumentPickerActivity.class)
                .putExtra(PACKAGE, pkg).putExtra(USER, user).putExtra(EMPTY, empty)
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, source.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false))
                .putExtra(Intent.EXTRA_MIME_TYPES, source.getStringArrayExtra(Intent.EXTRA_MIME_TYPES))
                .setType(source.getType());
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent request = getIntent();
        if (request.getBooleanExtra(EMPTY, false) || !allowed()) {
            TextView view = new TextView(this);
            view.setGravity(android.view.Gravity.CENTER);
            view.setText(top.niunaijun.blackbox.R.string.nyxia_empty_selection);
            setContentView(view);
            return;
        }
        if (state != null) return;
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(request.getType() == null ? "*/*" : request.getType())
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, request.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        String[] types = request.getStringArrayExtra(Intent.EXTRA_MIME_TYPES);
        if (types != null) pick.putExtra(Intent.EXTRA_MIME_TYPES, types);
        try {
            startActivityForResult(pick, PICK);
        } catch (android.content.ActivityNotFoundException e) {
            finish();
        }
    }

    private boolean allowed() {
        return AppPermissionStore.canReadDeviceMedia(getIntent().getStringExtra(PACKAGE), getIntent().getIntExtra(USER, -1));
    }

    private Uri remember(Uri uri) {
        if (uri == null || !ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())
                || getPackageName().equals(uri.getAuthority()) || uri.getAuthority() == null
                || uri.getAuthority().startsWith(getPackageName() + ".") || isSelection(uri)) return null;
        if (checkUriPermission(uri, android.os.Process.myPid(), android.os.Process.myUid(),
                Intent.FLAG_GRANT_READ_URI_PERMISSION) != android.content.pm.PackageManager.PERMISSION_GRANTED) return null;
        String key = UUID.randomUUID().toString();
        selections.put(key, new Selection(getIntent().getStringExtra(PACKAGE), getIntent().getIntExtra(USER, -1), uri));
        return new Uri.Builder().scheme("content").authority("media").appendPath(PREFIX).appendPath(key).build();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK && resultCode == RESULT_OK && data != null && allowed()) {
            Intent result = new Intent();
            Uri single = remember(data.getData());
            if (single != null) result.setData(single);
            ClipData input = data.getClipData();
            ClipData output = null;
            if (input != null) {
                for (int i = 0; i < Math.min(input.getItemCount(), selections.maxSize() - 1); i++) {
                    Uri item = remember(input.getItemAt(i).getUri());
                    if (item == null) continue;
                    if (output == null) output = ClipData.newRawUri("", item);
                    else output.addItem(new ClipData.Item(item));
                }
            }
            if (output != null) result.setClipData(output);
            if (single != null || output != null) setResult(RESULT_OK, result);
        }
        finish();
    }

    static boolean isSelection(Uri uri) {
        return uri.getPathSegments().size() == 2 && PREFIX.equals(uri.getPathSegments().get(0));
    }

    static Uri resolve(Uri uri) {
        Selection item = selections.get(uri.getLastPathSegment());
        if (item == null || item.user != BlackBoxMediaContract.getUserId(uri)) return null;
        try {
            String caller = BlackBoxCore.getBActivityManager().getPackageForPid(Binder.getCallingPid(), item.user);
            if (item.pkg.equals(caller) && AppPermissionStore.canReadDeviceMedia(caller, item.user)) return item.uri;
        } catch (RemoteException ignored) {
            // A lost process mapping invalidates access.
        }
        return null;
    }
}
