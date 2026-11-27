package com.example.webcamrobot;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.os.Bundle;
import android.os.Environment;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.io.File;

public class CapturasActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_capturas);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        // Contenedor donde pondremos las fotos
        LinearLayout container = findViewById(R.id.capturasContainer);

        // La carpeta donde se guardan las capturas
        File carpeta = new File(getExternalFilesDir(Environment.DIRECTORY_PICTURES), "capturas");
        File[] fotos = carpeta.listFiles();

        // Las fotos son grandes: las cargamos a 1/4 de tamaño para no llenar la memoria
        BitmapFactory.Options opciones = new BitmapFactory.Options();
        opciones.inSampleSize = 4;

        if (fotos != null) {
            for (int i = 0; i < fotos.length; i++) {
                Bitmap imagen = BitmapFactory.decodeFile(fotos[i].getPath(), opciones);

                // Girar la imagen 90º (el sensor guarda la foto en horizontal)
                Matrix giro = new Matrix();
                giro.postRotate(90);
                imagen = Bitmap.createBitmap(imagen, 0, 0, imagen.getWidth(), imagen.getHeight(), giro, true);

                ImageView imageView = new ImageView(this);
                imageView.setImageBitmap(imagen);
                imageView.setAdjustViewBounds(true);
                imageView.setPadding(0, 0, 0, 40);   // separación entre fotos

                container.addView(imageView);
            }
        }

        // Botón para borrar todas las capturas
        Button borrarButton = findViewById(R.id.borrarButton);

        // Botón para volver a la pantalla principal
        Button atrasButton = findViewById(R.id.atrasButton);

        borrarButton.setOnClickListener(v -> {
            if (fotos != null) {
                for (int i = 0; i < fotos.length; i++) {
                    fotos[i].delete();          // borra el archivo del móvil
                }
            }
            container.removeAllViews();         // quita las fotos de la pantalla
        });

        atrasButton.setOnClickListener(v -> finish());
    }
}