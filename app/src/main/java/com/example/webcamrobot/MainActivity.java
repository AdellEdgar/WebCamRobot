package com.example.webcamrobot;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.util.Log;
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

public class MainActivity extends AppCompatActivity {

    // Contenedor donde se mostrará la imagen de la cámara
    FrameLayout cameraPreviewFrameLayout;
    private android.hardware.Camera mCamera;       // la cámara
    private CameraPreview mCameraPreview;          // la vista que pinta la cámara
    private static final int CAMERA_PERMISSION_CODE = 100;  // código para identificar la petición de permiso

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

        // en Android 6+ hay que pedir el permiso de cámara en tiempo de ejecución
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.CAMERA}, CAMERA_PERMISSION_CODE);
        }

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