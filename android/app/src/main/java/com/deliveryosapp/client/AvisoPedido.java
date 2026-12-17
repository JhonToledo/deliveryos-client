package com.deliveryosapp.client;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.service.notification.StatusBarNotification;
import android.util.DisplayMetrics;
import android.view.View;
import android.widget.RemoteViews;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Map;

/**
 * El aviso fijo del pedido: UN solo aviso por pedido que se va actualizando con los datos que manda el servidor (push solo de datos, type = "aviso_pedido").
 * Existe solo mientras el repartidor lleva el pedido: etapas "camino" y "cerca", y "quitar". Lo demás llega como notificación corriente.
 * Ver deliveryos/docs/claude/apps-moviles.md.
 */
final class AvisoPedido {

    private static final String CANAL = "pedido_fijo_v1";          // los canales no se pueden cambiar: si hay que cambiar algo, id nuevo (v2)
    private static final String ETIQUETA = "pedido";
    private static final int NARANJA = 0xFFFF6B00;
    private static final long CADUCA_MS = 3L * 60 * 60 * 1000;     // si el servidor nunca manda el final, el teléfono lo quita solo
    private static final String SITIO = "https://deliveryosapp.com/";   // la foto del repartidor solo se baja de nuestro servidor
    private static final String FOTO = "aviso_foto_";              // copia en la caché mientras dura el aviso
    private static final int FOTO_MAX = 300 * 1024;
    private static final int[] CASILLAS = {R.id.aviso_c1, R.id.aviso_c2, R.id.aviso_c3, R.id.aviso_c4, R.id.aviso_c5, R.id.aviso_c6};
    private static final int[] GRANDES = {R.id.aviso_g1, R.id.aviso_g2, R.id.aviso_g3, R.id.aviso_g4, R.id.aviso_g5, R.id.aviso_g6};   // «ya está cerca»

    private AvisoPedido() {}

    static void mostrar(Context ctx, Map<String, String> d) {
        String codigoPedido = dato(d, "order_id");
        if (codigoPedido.isEmpty()) return;
        int id = codigoPedido.hashCode();
        NotificationManagerCompat avisos = NotificationManagerCompat.from(ctx);
        String etapa = dato(d, "etapa");
        if (etapa.equals("quitar")) {
            avisos.cancel(ETIQUETA, id);
            borrarFotos(ctx, FOTO + id + "_");
            return;
        }
        String titulo = dato(d, "titulo");
        if (titulo.isEmpty()) return;
        String texto = dato(d, "texto");
        String entrega = dato(d, "codigo");
        boolean cerca = etapa.equals("cerca");
        int avance = numero(dato(d, "avance"));
        crearCanal(ctx);
        NotificationCompat.Builder b = new NotificationCompat.Builder(ctx, CANAL).setContentTitle(titulo).setContentText(texto)
                .setSmallIcon(R.drawable.ic_aviso_barra).setColor(NARANJA).setPriority(NotificationCompat.PRIORITY_HIGH)
                .setStyle(new NotificationCompat.DecoratedCustomViewStyle())
                .setCustomContentView(chico(ctx, titulo, entrega, avance))
                .setCustomBigContentView(grande(ctx, titulo, texto, entrega, foto(ctx, id, dato(d, "foto")), avance, cerca))
                .setOngoing(true).setOnlyAlertOnce(!"1".equals(dato(d, "sonar"))).setShowWhen(false).setTimeoutAfter(CADUCA_MS)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)          // el código se ve también con la pantalla bloqueada (decisión del dueño)
                .setContentIntent(alTocar(ctx, id, codigoPedido, dato(d, "track"), dato(d, "status")));
        try {
            avisos.notify(ETIQUETA, id, b.build());
        } catch (SecurityException e) {
            // sin permiso de notificaciones (Android 13 o más): no se muestra nada
        }
    }

    /** Al cerrar sesión: no queda el pedido de esa cuenta en la pantalla. */
    static void quitarTodos(Context ctx) {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        for (StatusBarNotification s : nm.getActiveNotifications()) {
            if (ETIQUETA.equals(s.getTag())) nm.cancel(s.getTag(), s.getId());
        }
        borrarFotos(ctx, FOTO);
    }

    /** La foto pequeña del repartidor con esquinas redondeadas, o null (no tiene, o no hubo señal: el aviso sale igual, sin ella). */
    private static Bitmap foto(Context ctx, int id, String url) {
        if (!url.startsWith(SITIO)) return null;
        File copia = new File(ctx.getCacheDir(), FOTO + id + "_" + Integer.toHexString(url.hashCode()));
        if (!copia.exists() && !bajar(url, copia)) return null;
        Bitmap b = BitmapFactory.decodeFile(copia.getPath());
        if (b == null) {
            copia.delete();
            return null;
        }
        int lado = Math.min(b.getWidth(), b.getHeight());
        Bitmap img = Bitmap.createBitmap(lado, lado, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(img);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        c.drawRoundRect(new RectF(0, 0, lado, lado), lado * 0.27f, lado * 0.27f, p);
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
        c.drawBitmap(b, (lado - b.getWidth()) / 2f, (lado - b.getHeight()) / 2f, p);
        return img;
    }

    private static boolean bajar(String url, File destino) {
        File parcial = new File(destino.getPath() + ".parcial");
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(3000);
            c.setReadTimeout(3000);
            c.setInstanceFollowRedirects(false);
            if (c.getResponseCode() != 200) return false;
            try (InputStream entra = c.getInputStream(); OutputStream sale = new FileOutputStream(parcial)) {
                byte[] trozo = new byte[8192];
                int n, total = 0;
                while ((n = entra.read(trozo)) > 0) {
                    total += n;
                    if (total > FOTO_MAX) return false;
                    sale.write(trozo, 0, n);
                }
            }
            return parcial.renameTo(destino);
        } catch (Exception e) {
            return false;
        } finally {
            parcial.delete();
            if (c != null) c.disconnect();
        }
    }

    private static void borrarFotos(Context ctx, String comienzo) {
        File[] archivos = ctx.getCacheDir().listFiles();
        if (archivos == null) return;
        for (File f : archivos) {
            if (f.getName().startsWith(comienzo)) f.delete();
        }
    }

    private static RemoteViews chico(Context ctx, String titulo, String entrega, int avance) {
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.aviso_pedido_chico);
        v.setTextViewText(R.id.aviso_titulo, titulo);
        v.setViewVisibility(R.id.aviso_codigo, entrega.isEmpty() ? View.GONE : View.VISIBLE);
        v.setTextViewText(R.id.aviso_codigo, entrega);
        v.setImageViewBitmap(R.id.aviso_barra, barra(ctx, avance, 18, false));
        return v;
    }

    private static RemoteViews grande(Context ctx, String titulo, String texto, String entrega, Bitmap cara, int avance, boolean cerca) {
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.aviso_pedido);
        v.setTextViewText(R.id.aviso_titulo, titulo);
        v.setTextViewText(R.id.aviso_texto, texto);
        v.setViewVisibility(R.id.aviso_persona, cara != null ? View.VISIBLE : View.GONE);
        if (cara != null) v.setImageViewBitmap(R.id.aviso_persona, cara);
        v.setImageViewBitmap(R.id.aviso_barra, barra(ctx, avance, 58, true));
        boolean conCodigo = entrega.length() == CASILLAS.length;
        v.setViewVisibility(R.id.aviso_fila_codigo, conCodigo && !cerca ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.aviso_fila_grande, conCodigo && cerca ? View.VISIBLE : View.GONE);
        if (conCodigo) {
            int[] casillas = cerca ? GRANDES : CASILLAS;
            for (int i = 0; i < casillas.length; i++) v.setTextViewText(casillas[i], entrega.substring(i, i + 1));
        }
        return v;
    }

    /** La barra del recorrido como imagen: el local, el avance en naranja, la casa y donde va el pedido (la mascota, o un marcador en el aviso plegado). */
    static Bitmap barra(Context ctx, int avance, int altoDp, boolean conMoto) {
        DisplayMetrics m = ctx.getResources().getDisplayMetrics();
        float dp = Math.min(m.density, 2.5f);          // con más densidad la imagen pesa demasiado para un aviso
        int ancho = Math.round(Math.max(200, Math.min(m.widthPixels / m.density - (conMoto ? 76 : 118), 340)) * dp);
        int alto = Math.round(altoDp * dp);
        Bitmap img = Bitmap.createBitmap(ancho, alto, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(img);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        float punto = Math.min(altoDp, 20) * dp, linea = 5 * dp;
        float yLinea = alto - punto / 2;
        float x0 = punto / 2, x1 = ancho - punto / 2;
        float x = x0 + (x1 - x0) * Math.max(0, Math.min(100, avance)) / 100f;
        p.setColor(ContextCompat.getColor(ctx, R.color.aviso_linea));
        c.drawRoundRect(new RectF(x0, yLinea - linea / 2, x1, yLinea + linea / 2), linea / 2, linea / 2, p);
        p.setColor(NARANJA);
        c.drawRoundRect(new RectF(x0, yLinea - linea / 2, x, yLinea + linea / 2), linea / 2, linea / 2, p);
        cuadro(ctx, c, p, x0, yLinea, punto, 0xFFE4E4E7, R.drawable.ic_aviso_tienda);
        cuadro(ctx, c, p, x1, yLinea, punto, 0xFFE4E4E7, R.drawable.ic_aviso_casa);
        if (!conMoto) {                 // plegado: la mascota va aparte, a la izquierda; aquí solo se marca por dónde va
            float lado = 11 * dp;
            float cx = Math.max(x0 + punto, Math.min(x, x1 - punto));
            p.setColor(NARANJA);
            c.drawRoundRect(new RectF(cx - lado / 2, yLinea - lado / 2, cx + lado / 2, yLinea + lado / 2), 3 * dp, 3 * dp, p);
            return img;
        }
        Bitmap moto = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.aviso_moto);
        float h = Math.min(alto, 50 * dp), w = h * moto.getWidth() / moto.getHeight();
        float izq = Math.max(punto * 0.6f, Math.min(x - w / 2, ancho - w - punto * 0.6f));
        c.drawBitmap(moto, null, new RectF(izq, yLinea + linea / 2 - h, izq + w, yLinea + linea / 2), p);
        return img;
    }

    private static void cuadro(Context ctx, Canvas c, Paint p, float cx, float cy, float lado, int fondo, int icono) {
        p.setColor(fondo);
        c.drawRoundRect(new RectF(cx - lado / 2, cy - lado / 2, cx + lado / 2, cy + lado / 2), lado * 0.3f, lado * 0.3f, p);
        Drawable dib = ContextCompat.getDrawable(ctx, icono);
        if (dib == null) return;
        int m = Math.round(lado * 0.19f);
        dib.setBounds(Math.round(cx - lado / 2) + m, Math.round(cy - lado / 2) + m, Math.round(cx + lado / 2) - m, Math.round(cy + lado / 2) - m);
        dib.draw(c);
    }

    /** Tocar el aviso abre el seguimiento: lleva los mismos datos que una notificación de FCM, así que lo atiende el mismo código de la web. */
    private static PendingIntent alTocar(Context ctx, int id, String codigoPedido, String track, String estado) {
        Intent i = new Intent(ctx, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        i.putExtra("google.message_id", "aviso-" + codigoPedido);
        i.putExtra("type", "order_status");
        i.putExtra("track", track);
        i.putExtra("order_id", codigoPedido);
        i.putExtra("status", estado);
        return PendingIntent.getActivity(ctx, id, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void crearCanal(Context ctx) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        NotificationChannel fijo = new NotificationChannel(CANAL, "Tu pedido en camino", NotificationManager.IMPORTANCE_HIGH);
        fijo.setDescription("Por dónde va tu pedido, en un solo aviso, con el código de entrega");
        fijo.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        fijo.setShowBadge(false);
        nm.createNotificationChannel(fijo);
    }

    private static String dato(Map<String, String> d, String clave) {
        String v = d.get(clave);
        return v == null ? "" : v.trim();
    }

    private static int numero(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
