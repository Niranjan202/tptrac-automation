package com.framework.base;

import com.framework.utils.ConfigReader;
import com.framework.utils.Constants;
import com.microsoft.playwright.*;
import com.microsoft.playwright.options.RecordVideoSize;

import java.nio.file.Paths;

/**
 * Thread-safe Playwright/Browser/Page factory so tests can run in parallel
 * via testng.xml parallel="methods"/"classes".
 */
public class BrowserFactory {

    private static final ThreadLocal<Playwright> playwright = new ThreadLocal<>();
    private static final ThreadLocal<Browser> browser = new ThreadLocal<>();
    private static final ThreadLocal<BrowserContext> context = new ThreadLocal<>();
    private static final ThreadLocal<Page> page = new ThreadLocal<>();

    /**
     * True when this thread already has a live browser.
     *
     * The suite opens one browser per test class and reuses it across every method in that
     * class, so this guards against a second init leaking the first browser process.
     */
    public static boolean isInitialised() {
        return page.get() != null && browser.get() != null && browser.get().isConnected();
    }

    /**
     * The canvas a headless run renders and records at.
     *
     * Full HD rather than anything smaller because TPTrac is a desktop application with a wide
     * navigation rail and wide data grids; give it a narrow page and controls move, wrap, or
     * overlap, and tests start failing for reasons that have nothing to do with the application.
     */
    private static final int VIEW_WIDTH = 1920;
    private static final int VIEW_HEIGHT = 1080;

    /** Opens a browser for this thread, or does nothing if one is already open. */
    public static void initBrowserIfNeeded() {
        if (!isInitialised()) {
            initBrowser();
        }
    }

    public static void initBrowser() {
        playwright.set(Playwright.create());

        String browserName = ConfigReader.getBrowser();
        boolean headless = ConfigReader.isHeadless();

        BrowserType.LaunchOptions launchOptions = new BrowserType.LaunchOptions()
                .setHeadless(headless)
                // Deliberate pause between actions so a headed run can be followed
                // by eye. Override with -Dslowmo=0 for fast CI runs.
                .setSlowMo(ConfigReader.getSlowMo())
                // "--start-maximized" only means anything when there is a window manager to
                // maximize against, so it does nothing at all in headless. Headless needs the
                // window size stated outright; without it Chromium opens its default 800x600.
                .setArgs(java.util.List.of(headless
                        ? "--window-size=" + VIEW_WIDTH + "," + VIEW_HEIGHT
                        : "--start-maximized"));

        Browser b = switch (browserName.toLowerCase()) {
            case "firefox" -> playwright.get().firefox().launch(launchOptions);
            case "webkit" -> playwright.get().webkit().launch(launchOptions);
            // "chrome"/"edge" drive the real installed browser via Playwright
            // channels; "chromium" (default) uses Playwright's bundled build.
            case "chrome" -> playwright.get().chromium().launch(launchOptions.setChannel("chrome"));
            case "edge" -> playwright.get().chromium().launch(launchOptions.setChannel("msedge"));
            default -> playwright.get().chromium().launch(launchOptions);
        };
        browser.set(b);

        // HEADED: no viewport, so the page fills the real maximized window and a watcher sees
        // the app exactly as a user would.
        //
        // HEADLESS: an explicit 1920x1080 viewport, because there is no window to fill. Leaving
        // it null there did NOT give a large page — it gave Chromium's default 800x600, which is
        // a phone-sized canvas for a desktop application: it changes which elements are on
        // screen, can trigger responsive layouts, and lets one control sit over another. It also
        // wrecked the recordings, since Playwright fits the picture into the video frame without
        // ever scaling it UP, so an 800x600 page sat in the middle of a 1920x1080 video
        // surrounded by black.
        Browser.NewContextOptions contextOptions = new Browser.NewContextOptions()
                // Required by the Upload module, which downloads a template and then uploads
                // it back. Without this Playwright cancels downloads instead of saving them.
                .setAcceptDownloads(true)
                .setRecordVideoDir(Paths.get(Constants.VIDEO_DIR))
                // Matches the viewport, so the recording fills the frame edge to edge.
                .setRecordVideoSize(new RecordVideoSize(VIEW_WIDTH, VIEW_HEIGHT));

        if (headless) {
            contextOptions.setViewportSize(VIEW_WIDTH, VIEW_HEIGHT);
        } else {
            contextOptions.setViewportSize(null);
        }

        BrowserContext ctx = b.newContext(contextOptions);
        ctx.setDefaultTimeout(ConfigReader.getTimeout());
        context.set(ctx);

        page.set(ctx.newPage());
    }

    public static Page getPage() {
        return page.get();
    }

    public static BrowserContext getContext() {
        return context.get();
    }

    public static void closeBrowser() {
        if (context.get() != null) context.get().close();
        if (browser.get() != null) browser.get().close();
        if (playwright.get() != null) playwright.get().close();

        page.remove();
        context.remove();
        browser.remove();
        playwright.remove();
    }
}
