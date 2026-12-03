package com.example.webcamrobot;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.text.format.Formatter;
import android.util.Log;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.util.StringTokenizer;
import java.util.concurrent.Semaphore;

public class MainActivity extends AppCompatActivity {

    // Contenedor donde se mostrará la imagen de la cámara
    FrameLayout cameraPreviewFrameLayout;
    private android.hardware.Camera mCamera;       // la cámara
    private CameraPreview mCameraPreview;          // la vista que pinta la cámara
    private static final int CAMERA_PERMISSION_CODE = 100;  // código para identificar la petición de permiso
    private File mediaFile = null;
    private File mediaStorageDir = null;
    private Handler handlerNetworkExecutorResult;   // buzón: el hilo del servidor deja aquí las órdenes
    private NetworkExecutor networkExecutor;   // hilo del servidor web
    // Semáforo de 1 permiso: o se escribe IMG.jpg o se lee, nunca las dos cosas a la vez
    private final Semaphore semaforoFoto = new Semaphore(1);
    private boolean haciendoFoto = false;   // true mientras la cámara está haciendo una foto
    private boolean guardarCaptura = false;   // true solo si la foto la pide el botón Capture

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        cameraPreviewFrameLayout = (FrameLayout) findViewById(R.id.cameraView);

        // Si no hay permiso, lo pedimos. La cámara se abre en onResume()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.CAMERA}, CAMERA_PERMISSION_CODE);
        }

        Button hacerFoto = findViewById(R.id.button_capture);
        hacerFoto.setOnClickListener(v -> {
            guardarCaptura = true;
            captureCamera();
        });

        // Abrir la pantalla de capturas
        Button verCapturasButton = findViewById(R.id.verCapturasButton);
        verCapturasButton.setOnClickListener(v ->
                startActivity(new Intent(this, CapturasActivity.class)));

        // Handler, el buzón donde el hilo del servidor deja las órdenes.
        // Looper.getMainLooper() → handleMessage se ejecuta en el hilo PRINCIPAL
        handlerNetworkExecutorResult = new Handler(Looper.getMainLooper()) {
            @Override
            public void handleMessage(Message msg) {
                String orden = (String) msg.obj;
                Log.d("handlerNetworkExecutorResult", "Orden recibida: " + orden);

                if (orden != null) {
                    if (orden.equals("FORWARD")) {
                        forward();
                    } else if (orden.equals("BACKWARD")) {
                        backward();
                    } else if (orden.equals("LEFT")) {
                        left();
                    } else if (orden.equals("RIGHT")) {
                        right();
                    } else if (orden.equals("STOP")) {      // Añadido: el PDF no tiene este caso
                        stop();
                    } else if (orden.equals("SIDELEFT")) {
                        sideLeft();
                    } else if (orden.equals("SIDERIGHT")) {
                        sideRight();
                    } else if (orden.equals("INCREASE")) {
                        increaseVelocity();
                    } else if (orden.equals("DECREASE")) {
                        decreaseVelocity();
                    } else if (orden.equals("CAPTURE")) {
                        guardarCaptura = true;
                        captureCamera();
                    } else if (orden.startsWith("MSG:")) {
                        Toast.makeText(MainActivity.this, orden.substring(4), Toast.LENGTH_LONG).show();
                    } else if (orden.equals("CAMERA")) {
                        captureCamera();
                    }
                }
            }
        };

        // Arrancar el servidor web
        // OBLIGATORIO después de crear el handler, ya que el hilo lo usa, y si arranco el hilo antes de crear el handler dará excepción
        networkExecutor = new NetworkExecutor();
        networkExecutor.start();   // start(), NO run()

        // Para mostrar la URL del servidor
        TextView httpURL = findViewById(R.id.httpURL);
        WifiManager wifiManager = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        int ip = wifiManager.getConnectionInfo().getIpAddress();
        String ipTexto = Formatter.formatIpAddress(ip);
        httpURL.setText("http://" + ipTexto + ":8082");
    }

    // Provisional: aún no hay robot, solo muestro la orden
    private void forward()  { Toast.makeText(this, "FORWARD", Toast.LENGTH_SHORT).show(); }
    private void backward() { Toast.makeText(this, "BACKWARD", Toast.LENGTH_SHORT).show(); }
    private void left()     { Toast.makeText(this, "LEFT", Toast.LENGTH_SHORT).show(); }
    private void right()    { Toast.makeText(this, "RIGHT", Toast.LENGTH_SHORT).show(); }
    private void stop()     { Toast.makeText(this, "STOP", Toast.LENGTH_SHORT).show(); }
    private void sideLeft()         { Toast.makeText(this, "LATERAL IZQ", Toast.LENGTH_SHORT).show(); }
    private void sideRight()        { Toast.makeText(this, "LATERAL DCHA", Toast.LENGTH_SHORT).show(); }
    private void increaseVelocity() { Toast.makeText(this, "+ VELOCIDAD", Toast.LENGTH_SHORT).show(); }
    private void decreaseVelocity() { Toast.makeText(this, "- VELOCIDAD", Toast.LENGTH_SHORT).show(); }


    // Abre la cámara trasera (id 0). Devuelve null si no se puede.
    private android.hardware.Camera getCameraInstance() {
        android.hardware.Camera camera = null;
        try {
            camera = android.hardware.Camera.open(0);
        } catch (Exception e) {
            // La cámara no existe, está en uso o no hay permiso
            Log.d("getCameraInstance", "ERROR: " + e);
        }
        return camera;
    }


    // Inicializar mCamera, CameraPreview y añadirlo al FrameLayout
    private void startCamera() {
        haciendoFoto = false;   // por si se minimizó la app a mitad de una foto
        mCamera = getCameraInstance();
        if (mCamera == null) {
            Toast.makeText(this, "No se pudo abrir la cámara", Toast.LENGTH_LONG).show();
            return;
        }
        mCameraPreview = new CameraPreview(this, mCamera);
        cameraPreviewFrameLayout.addView(mCameraPreview);
    }


    // Modificado respecto al PDF: getExternalFilesDir en vez de la carpeta pública,
    // porque en Android 10+ la carpeta pública da "Permission denied"
    private File getOutputMediaFile() {
        if (mediaStorageDir == null) {
            mediaStorageDir = new File(getExternalFilesDir(Environment.DIRECTORY_PICTURES), "MyCameraApp");
            if (!mediaStorageDir.exists()) {
                if (!mediaStorageDir.mkdirs()) {
                    Log.d("MyCameraApp", "failed to create directory");
                    return null;
                }
            }
        }
        if (mediaFile == null) {
            mediaFile = new File(mediaStorageDir.getPath() + File.separator + "IMG.jpg");
        }
        return mediaFile;
    }


    // Devuelve un archivo nuevo en la carpeta "capturas" para cada foto
    private File getCaptureFile() {
        File capturasDir = new File(getExternalFilesDir(Environment.DIRECTORY_PICTURES), "capturas");
        if (!capturasDir.exists()) {
            if (!capturasDir.mkdirs()) {
                Log.d("Capturas", "failed to create directory");
                return null;
            }
        }
        String nombre = "IMG_" + System.currentTimeMillis() + ".jpg";
        return new File(capturasDir, nombre);
    }


    public void captureCamera() {
        // No se hace otra foto hasta que termine la anterior
        if (mCamera != null && !haciendoFoto) {
            haciendoFoto = true;
            try {
                mCamera.takePicture(null, null, mPicture);
            } catch (RuntimeException e) {
                haciendoFoto = false;
                Log.e("captureCamera", "ERROR: " + e);
            }
        }
    }


    android.hardware.Camera.PictureCallback mPicture = new
            android.hardware.Camera.PictureCallback() {
                @Override
                public void onPictureTaken(byte[] data, android.hardware.Camera camera) {

                    // Al hacer la foto el preview se congela
                    // Con esto vuelvo a ver el preview tras la foto
                    camera.startPreview();
                    haciendoFoto = false;   // la foto ha terminado, ya se puede hacer otra

                    byte[] resized = resizeImage(data);
                    File pictureFile = getOutputMediaFile();
                    if (pictureFile == null) {
                        return;
                    }

                    semaforoFoto.acquireUninterruptibly();   // pido el turno
                    try {
                        FileOutputStream fos = new FileOutputStream(pictureFile);
                        fos.write(resized);
                        fos.close();
                    } catch (Exception e) {
                        Log.e("onPictureTaken", "ERROR:" + e);
                    } finally {
                        semaforoFoto.release();              // devuelvo el turno, pase lo que pase
                    }

                    // Se guarda solo si la foto la pide el boton hacerFoto
                    if (guardarCaptura) {
                        guardarCaptura = false;

                        // Guardar también una copia a resolución completa en "capturas"
                        File capturaFile = getCaptureFile();
                        if (capturaFile != null) {
                            try {
                                FileOutputStream fos2 = new FileOutputStream(capturaFile);
                                fos2.write(data);   // data = foto original, sin redimensionar
                                fos2.close();
                            } catch (Exception e) {
                                Log.e("onPictureTaken", "ERROR copia: " + e);
                            }
                        }
                    }
                }
            };


    byte[] resizeImage(byte[] input) {
        // Modificado: decodificar ya reducida (1/8) → mucho más rápido que a 4000x3000
        BitmapFactory.Options opciones = new BitmapFactory.Options();
        opciones.inSampleSize = 8;
        Bitmap originalBitmap = BitmapFactory.decodeByteArray(input, 0, input.length, opciones);

        // Escalar en horizontal (320x240) y girar 90º → 240x320 en vertical
        Bitmap resizedBitmap = Bitmap.createScaledBitmap(originalBitmap, 320, 240, true);
        Matrix giro = new Matrix();
        giro.postRotate(90);
        resizedBitmap = Bitmap.createBitmap(resizedBitmap, 0, 0,
                resizedBitmap.getWidth(), resizedBitmap.getHeight(), giro, true);

        ByteArrayOutputStream blob = new ByteArrayOutputStream();
        resizedBitmap.compress(Bitmap.CompressFormat.JPEG, 80, blob);   // calidad 80: pesa menos, se nota poco
        return blob.toByteArray();
    }


    // Al volver a la app: abrir la cámara si no está abierta y hay permiso
    @Override
    protected void onResume() {
        super.onResume();
        if (mCamera == null && ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        }
    }

    // Al salir de la app: liberar la cámara y quitar el preview
    @Override
    protected void onPause() {
        super.onPause();
        if (mCamera != null) {
            mCamera.stopPreview();
            mCamera.release();
            mCamera = null;
        }
        cameraPreviewFrameLayout.removeAllViews();
    }


    // Se llama cuando el usuario acepta o rechaza el permiso
    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == CAMERA_PERMISSION_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startCamera();
            } else {
                Toast.makeText(this, "Sin permiso de cámara", Toast.LENGTH_LONG).show();
            }
        }
    }


    // Clase adicional: hilo que hace de servidor web
    public class NetworkExecutor extends Thread {

        private static final int HTTP_SERVER_PORT = 8082;   // puerto del servidor
        String fileStr;   // contenido de index.html

        public NetworkExecutor() {
            fileStr = readResourceTextFile();
        }

        @Override
        public void run() {
            ServerSocket unSocket;

            // Abrir el puerto UNA sola vez
            try {
                unSocket = new ServerSocket(HTTP_SERVER_PORT);
            } catch (IOException e) {
                Log.e("NetworkExecutor", "No se pudo abrir el puerto: " + e);
                return;
            }

            // HTTP exige que las líneas acaben en \r\n; así println() lo hace solo
            System.setProperty("line.separator", "\r\n");

            while (true) {
                try {
                    Socket scliente = unSocket.accept();   // espera a que se conecte un navegador

                    // Objetos para leer y escribir en el socket
                    BufferedReader in = new BufferedReader(
                            new InputStreamReader(scliente.getInputStream()));
                    PrintStream out = new PrintStream(
                            new BufferedOutputStream(scliente.getOutputStream()));

                    // Primera línea de la petición. Ej: "GET /forward HTTP/1.1"
                    String cadena = in.readLine();
                    Log.d("NetworkExecutor", "Petición: " + cadena);

                    // Decodificar la petición
                    if (cadena != null) {
                        StringTokenizer st = new StringTokenizer(cadena);
                        String commandString = st.nextToken().toUpperCase();   // "GET"

                        if (commandString.equals("GET")) {
                            String urlObjectString = st.nextToken();           // "/forward"
                            Log.v("urlObjectString", urlObjectString);

                            // PASO 16: página principal
                            if (urlObjectString.toUpperCase().startsWith("/INDEX.HTML") ||
                                    urlObjectString.toUpperCase().equals("/INDEX.HTM") ||
                                    urlObjectString.equals("/")) {
                                enviarIndex(out);
                            }
                            // PASO 17: órdenes de movimiento → orden al Handler + devolver la página
                            else if (urlObjectString.toUpperCase().startsWith("/FORWARD")) {
                                showDisplayMessage("FORWARD");
                                enviarIndex(out);
                            }
                            else if (urlObjectString.toUpperCase().startsWith("/BACKWARD")) {
                                showDisplayMessage("BACKWARD");
                                enviarIndex(out);
                            }
                            else if (urlObjectString.toUpperCase().startsWith("/LEFT")) {
                                showDisplayMessage("LEFT");
                                enviarIndex(out);
                            }
                            else if (urlObjectString.toUpperCase().startsWith("/RIGHT")) {
                                showDisplayMessage("RIGHT");
                                enviarIndex(out);
                            }
                            else if (urlObjectString.toUpperCase().startsWith("/STOP")) {
                                showDisplayMessage("STOP");
                                enviarIndex(out);
                            }
                            else if (urlObjectString.toUpperCase().startsWith("/SIDELEFT")) {
                                showDisplayMessage("SIDELEFT");
                                enviarIndex(out);
                            }
                            else if (urlObjectString.toUpperCase().startsWith("/SIDERIGHT")) {
                                showDisplayMessage("SIDERIGHT");
                                enviarIndex(out);
                            }
                            else if (urlObjectString.toUpperCase().startsWith("/INCREASE")) {
                                showDisplayMessage("INCREASE");
                                enviarIndex(out);
                            }
                            else if (urlObjectString.toUpperCase().startsWith("/DECREASE")) {
                                showDisplayMessage("DECREASE");
                                enviarIndex(out);
                            }
                            else if (urlObjectString.toUpperCase().startsWith("/CAPTURE")) {
                                showDisplayMessage("CAPTURE");
                                enviarIndex(out);
                            }
                            // Añadido: formulario SHOW MESSAGE → llega como /message?text=hola
                            else if (urlObjectString.toUpperCase().startsWith("/MESSAGE")) {
                                String texto = "";
                                int pos = urlObjectString.indexOf("text=");
                                if (pos != -1) {
                                    texto = URLDecoder.decode(urlObjectString.substring(pos + 5), "UTF-8");
                                }
                                showDisplayMessage("MSG:" + texto);
                                enviarIndex(out);
                            }

                            // PASO 18: el navegador pide la imagen de la cámara
                            else if (urlObjectString.toUpperCase().startsWith("/CAMERA.JPG") ||
                                    urlObjectString.toUpperCase().startsWith("/CAMERA.")) {

                                showDisplayMessage("CAMERA");   // pedir una foto nueva para la próxima vez

                                semaforoFoto.acquireUninterruptibly();   // nadie escribe IMG.jpg mientras lo leo
                                try {
                                    File cameraFile = getOutputMediaFile();
                                    if (cameraFile != null && cameraFile.exists()) {
                                        String headerStr = getHTTP_Header(CODE_OK, "image/jpeg",
                                                (int) cameraFile.length());
                                        out.print(headerStr);

                                        // Enviar el archivo en bloques de 4096 bytes
                                        FileInputStream fis = new FileInputStream(cameraFile);
                                        byte[] buffer = new byte[4096];
                                        int n;
                                        while ((n = fis.read(buffer)) > 0) {
                                            out.write(buffer, 0, n);
                                        }
                                        fis.close();
                                        out.flush();
                                    }
                                } finally {
                                    semaforoFoto.release();
                                }
                            }
                        }
                    }
                    out.flush();
                    scliente.close();   // cerrar la conexión con este navegador
                } catch (IOException e) {
                    Log.e("NetworkExecutor", "ERROR: " + e);
                }
            }
        }

        // Envía la cabecera + index.html al navegador
        private void enviarIndex(PrintStream out) {
            String headerStr = getHTTP_Header(CODE_OK, "text/html", fileStr.length());
            out.print(headerStr);
            out.println(fileStr);
            out.flush();
        }

        // Deja una orden en el buzón (Handler) para que la ejecute el hilo principal
        private void showDisplayMessage(String orden) {
            handlerNetworkExecutorResult.obtainMessage(0, orden).sendToTarget();
        }

        // Códigos de estado HTTP
        final public int CODE_OK = 200;
        final public int CODE_BADREQUEST = 400;
        final public int CODE_FORBIDDEN = 403;
        final public int CODE_NOTFOUND = 404;
        final public int CODE_INTERNALSERVERERROR = 500;
        final public int CODE_NOTIMPLEMENTED = 501;

        // Construye la cabecera completa
        private String getHTTP_Header(int headerStatusCode, String headerContentType, int headerFileLength) {
            String result = getHTTP_HeaderStatus(headerStatusCode) +
                    "\r\n" +
                    getHTTP_HeaderContentLength(headerFileLength) +
                    getHTTP_HeaderContentType(headerContentType) +
                    "\r\n";
            return result;
        }

        // Línea 1: "HTTP/1.0 200 OK", "HTTP/1.0 404 Not Found"...
        private String getHTTP_HeaderStatus(int headerStatusCode) {
            String result = "";
            switch (headerStatusCode) {
                case CODE_OK:
                    result = "200 OK"; break;
                case CODE_BADREQUEST:
                    result = "400 Bad Request"; break;
                case CODE_FORBIDDEN:
                    result = "403 Forbidden"; break;
                case CODE_NOTFOUND:
                    result = "404 Not Found"; break;
                case CODE_INTERNALSERVERERROR:
                    result = "500 Internal Server Error"; break;
                case CODE_NOTIMPLEMENTED:
                    result = "501 Not Implemented"; break;
            }
            return ("HTTP/1.0 " + result);
        }

        // Línea 2: "Content-Length: 523"
        private String getHTTP_HeaderContentLength(int headerFileLength) {
            return "Content-Length: " + headerFileLength + "\r\n";
        }

        // Línea 3: "Content-Type: text/html"
        private String getHTTP_HeaderContentType(String headerContentType) {
            return "Content-Type: " + headerContentType + "\r\n";
        }

        // Lee res/raw/index.html y lo devuelve como String
        public String readResourceTextFile() {
            String fileStr = "";

            InputStream is = getResources().openRawResource(R.raw.index);
            BufferedReader br = new BufferedReader(new InputStreamReader(is));
            String readLine = null;

            try {
                while ((readLine = br.readLine()) != null) {
                    fileStr = fileStr + readLine + "\r\n";
                }
            } catch (IOException e) {
                e.printStackTrace();
            }

            return fileStr;
        }
    }
}