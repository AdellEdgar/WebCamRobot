package com.example.webcamrobot;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.os.Environment;
import android.util.Log;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;

public class MainActivity extends AppCompatActivity {

    // Contenedor donde se mostrará la imagen de la cámara
    FrameLayout cameraPreviewFrameLayout;
    private android.hardware.Camera mCamera;       // la cámara
    private CameraPreview mCameraPreview;          // la vista que pinta la cámara
    private static final int CAMERA_PERMISSION_CODE = 100;  // código para identificar la petición de permiso
    private static File mediaFile = null;
    private static File mediaStorageDir = null;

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
        hacerFoto.setOnClickListener(v -> captureCamera());

        // Abrir la pantalla de capturas
        Button verCapturasButton = findViewById(R.id.verCapturasButton);
        verCapturasButton.setOnClickListener(v ->
                startActivity(new Intent(this, CapturasActivity.class)));
    }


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
        mCamera = getCameraInstance();
        if (mCamera == null) {
            Toast.makeText(this, "No se pudo abrir la cámara", Toast.LENGTH_LONG).show();
            return;
        }
        mCameraPreview = new CameraPreview(this, mCamera);
        cameraPreviewFrameLayout.addView(mCameraPreview);
    }


    private static File getOutputMediaFile() {
        if (mediaStorageDir == null){
            mediaStorageDir = new
                    File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "MyCameraApp");
            if (!mediaStorageDir.exists()) {
                if (!mediaStorageDir.mkdirs()) {
                    Log.d("MyCameraApp", "failed to create directory");
                    return null;
                }
            }
        }
        if (mediaFile==null) {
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


    public void captureCamera(){
        if (mCamera!=null) {
            mCamera.takePicture(null, null, mPicture);
        }
    }


    android.hardware.Camera.PictureCallback mPicture = new
            android.hardware.Camera.PictureCallback() {
                @Override
                public void onPictureTaken(byte[] data, android.hardware.Camera camera) {

                    // Al hacer la foto el preview se congela
                    // Con esto vuelvo a ver el preview tras la foto
                    camera.startPreview();

                    byte[] resized = resizeImage(data);
                    File pictureFile = getOutputMediaFile();
                    if (pictureFile == null) {
                        return;
                    }
                    try {
                        FileOutputStream fos = new FileOutputStream(pictureFile);
                        fos.write(resized);
                        fos.close();
                    } catch (Exception e) {
                        Log.e("onPictureTaken", "ERROR:" + e);
                    }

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
            };


    byte[] resizeImage(byte[] input) {
        Bitmap originalBitmap = BitmapFactory.decodeByteArray(input, 0, input.length);
        Bitmap resizedBitmap = Bitmap.createScaledBitmap(originalBitmap, 80, 107,
                true);
        ByteArrayOutputStream blob = new ByteArrayOutputStream();
        resizedBitmap.compress(Bitmap.CompressFormat.JPEG, 100, blob);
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
}