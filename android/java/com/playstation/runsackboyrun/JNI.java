package com.playstation.runsackboyrun;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Typeface;
import android.net.Uri;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.widget.Toast;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * What the native game calls, mostly from its own thread. The names and signatures are the game's: it looks up every
 * one of them at the start. The services behind many of them are gone, so those answer as they do without a server.
 */
public class JNI {
    static {
        System.loadLibrary("RSBR");
    }

    public native boolean Back();

    public native void JNIEnterBackgroundState();

    public native void SetFilesDir(String path, String user);

    public native void SetUniqueDeviceID(String id);

    static native void SetPlayerName(String name);

    /** Pixels between the screen edges and the menus: left and right, top and bottom. */
    static native void SetEdges(int side, int top);

    // ------------------------------------------------------------ store

    // Every item is free: Google Play no longer sells the game, and it cannot bill this build.
    private static final String[] SKUS = {"doublebubbles", "stickerchance", "freeboost", "autoshield", "santaclaus",
            "bubblepack1", "bubblepack2", "bubblepack3", "bubblepack4", "bubblepack5", "bubblepack6", "bubblepacksale",
            "heartpack1", "heartpack2", "heartpack3", "heartpack4", "heartpack5", "heartpack6", "bumperpack",
            "megapack"};
    private static final String PREFIX = "com.playstation.runsackboyrun.";

    // The game awards the item itself when it sees this, once, then resets it and saves. Java must award nothing.
    private static volatile boolean purchased;

    public static boolean iap_PurchaseAvailable() {
        return true;
    }

    public static boolean iap_RequestProductData() {
        return true;
    }

    public static boolean iap_ProductDataAvailable() {
        return true;
    }

    public static int iap_GetProductCount() {
        return SKUS.length;
    }

    public static int iap_FindProduct(String sku) {
        return sku.startsWith(PREFIX) ? Arrays.asList(SKUS).indexOf(sku.substring(PREFIX.length())) : -1;
    }

    public static String iap_GetProductPriceString(int product) {
        return "FREE";
    }

    public static boolean iap_RequestPurchase(int product) {
        purchased = product >= 0 && product < SKUS.length;
        return purchased;
    }

    public static boolean iap_PurchaseSucceeded() {
        return purchased;
    }

    public static boolean iap_PurchaseFailed() {
        return false;
    }

    public static boolean iap_PurchaseCancelled() {
        return false;
    }

    public static void iap_ResetPurchase() {
        purchased = false;
    }

    // ------------------------------------------------------------ music and text

    public static boolean PlayMusic(String name, boolean loop) {
        return Music.play(name, loop);
    }

    public static void StopMusic() {
        Music.stop();
    }

    public static void PauseMusic() {
        Music.want(false);
    }

    public static void ResumeMusic() {
        Music.want(true);
    }

    public static void RestartMusic() {
        Music.restart();
    }

    public static void SetMusicVolume(float volume) {
        Music.setVolume(volume);
    }

    private static final Map<String, Typeface> fonts = new HashMap<>();

    private static Paint paint(String font, float size) {
        Paint paint = new Paint();
        paint.setTextSize(Math.max(8, Math.min(500, size)));
        paint.setAntiAlias(true);
        paint.setSubpixelText(true);
        paint.setColor(Color.WHITE);
        synchronized (fonts) {
            paint.setTypeface(fonts.computeIfAbsent(font,
                    f -> Typeface.createFromAsset(RSBR.instance.getAssets(), "fonts/" + f + ".ttf")));
        }
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SCREEN));
        return paint;
    }

    public static int RenderTextWidth(String text, String font, float size) {
        return (int) (paint(font, size).measureText(text) + 2);
    }

    public static void RenderText(String text, String font, float size, int texture, int x, int y) {
        Paint paint = paint(font, size);
        float height = paint.getTextSize();
        Bitmap bitmap = Bitmap.createBitmap((int) (paint.measureText(text) + 2), (int) height + 4,
                Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Color.argb(0, 255, 255, 255));
        new Canvas(bitmap).drawText(text, 1, height * 0.8f + 1, paint);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture);
        GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, x, y, bitmap);
        bitmap.recycle();
    }

    // ------------------------------------------------------------ system

    public static float GetDisplayDensity() {
        return RSBR.instance.getResources().getDisplayMetrics().density;
    }

    public static boolean droid_CheckAndroid43() {
        return true;
    }

    public static void OpenURL(String url) {
        try {
            RSBR.instance.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException e) {
            // no browser: nothing to open
        }
    }

    public static void ShowSystemMsgAndroid(String text) {
        RSBR.instance.runOnUiThread(() -> Toast.makeText(RSBR.instance, text, Toast.LENGTH_LONG).show());
    }

    // The shop and the daily chest ask this first. Both work without a network now.
    public static boolean IsInternetAvailableAndroid() {
        return true;
    }

    // The daily chest compares the phone's clock with the server's, and that server is gone.
    public static int GetServerTime() {
        return (int) (System.currentTimeMillis() / 1000);
    }

    public static void CheckServerTime() {
    }

    // shortcut: no "come back" notifications, they would need a permission; add them if somebody misses them.
    public static void SetupLocalAndroidNotification(int id, int seconds, int badge, boolean sound, String text,
            int icon, String title) {
    }

    // ------------------------------------------------------------ Facebook: its button now sets the player's name

    public static void facebook_Login(boolean askPermission) {
        RSBR.instance.runOnUiThread(RSBR.instance::askName);
    }

    public static void facebook_Logout() {
    }

    public static boolean facebook_LoggingIn() {
        return false;
    }

    public static boolean facebook_RequestingPermissions() {
        return false;
    }

    public static boolean facebook_HasPublishPermissions() {
        return false;
    }

    public static boolean facebook_HasConnection() {
        return false;
    }

    public static void facebook_RequestPublishPermissions() {
    }

    public static void facebook_SetBragSuccess(boolean success) {
    }

    public static boolean facebook_GetBragSuccess() {
        return false;
    }

    public static void facebook_Share(int type, String a, String b, String c, String d, String e) {
    }

    public static void facebook_Brag(String a, String b, String c) {
    }

    public static void facebook_SendScore(long score) {
    }

    public static void facebook_UpdateLeaderboard() {
    }

    public static int facebook_GotLeaderboard() {
        return 4; // "not updated", the state before a login
    }

    public static int facebook_GetNumLeaderBoardResults() {
        return 0;
    }

    public static String facebook_GetLeaderboardName(int row) {
        return "";
    }

    public static long facebook_GetLeaderboardID(int row) {
        return 0;
    }

    public static long facebook_GetLeaderboardScore(int row) {
        return 0;
    }

    public static int facebook_GetMyLeaderboardPosition() {
        return 0;
    }

    public static boolean facebook_GetProfilePictureDataReady(int row) {
        return false;
    }

    public static boolean facebook_GetBragStatus(int costume) {
        return false;
    }

    public static void facebook_SetProfilePictureDataNotReady() {
    }

    public static int[] facebook_GetFacebookProfilePixels(int row) {
        return new int[64 * 64];
    }

    public static void facebook_ResetScore() {
    }

    // ------------------------------------------------------------ dead servers: every request fails at once

    private static volatile boolean downloadFailed;
    private static volatile boolean voucherFailed;
    private static volatile int psnLogin;

    public static boolean droid_NetFileDownloadBegin(String url) {
        downloadFailed = true;
        return true;
    }

    public static boolean droid_NetFileDownloadSucceeded() {
        return false;
    }

    public static boolean droid_NetFileDownloadFailed() {
        return downloadFailed;
    }

    public static byte[] droid_NetFileDownloadGetData() {
        return null;
    }

    public static boolean droid_NetFileDownloadEnd() {
        boolean was = downloadFailed;
        downloadFailed = false;
        return was;
    }

    public static void droid_VoucherRedeem(String url, byte[] certificate, int length) {
        voucherFailed = true;
    }

    public static boolean droid_NetRequestVoucherSucceeded() {
        return false;
    }

    public static boolean droid_NetRequestVoucherFailed() {
        return voucherFailed;
    }

    public static String droid_NetRequestGetVoucherData() {
        return "";
    }

    public static void droid_ResetVoucherRead() {
        voucherFailed = false;
    }

    public static void CompanionUtilSignin() {
        psnLogin = 3; // failed
    }

    public static int droid_PSNGetLoginState() {
        return psnLogin;
    }

    public static void droid_PSNSetLoginState(int state) {
        psnLogin = state;
    }

    public static String droid_GetRegion() {
        return "";
    }

    public static boolean advert_isReady(int zone) {
        return false;
    }

    public static void advert_showAdvert(int zone) {
    }

    public static boolean advert_getReward(int zone) {
        return false;
    }

    public static void AnalyticsEnable(boolean on) {
    }

    public static void AnalyticsSendSocial(int tracker, String a, String b, String c) {
    }

    public static void AnalyticsSendEvent(int tracker, String a, String b, String c, int value) {
    }

    public static void AnalyticsSendCustomMetric(int tracker, int index, String value) {
    }

    public static void AnalyticsSendCustomDimension(int tracker, int index, String value) {
    }
}
