package com.example.projetogps

import android.content.Intent
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var textoStatus: TextView
    private lateinit var textoTempo: TextView
    private lateinit var gerenciadorLocalizacao: LocationManager
    private val listaLocalizacoes = mutableListOf<Location>()
    private var tempoInicio: Long = 0L
    private var agendador = Handler(Looper.getMainLooper())
    private var emAndamento = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { view, insets ->
            val barrasSistema = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(
                barrasSistema.left,
                barrasSistema.top,
                barrasSistema.right,
                barrasSistema.bottom
            )
            insets
        }

        textoStatus = findViewById(R.id.txtStatus)
        textoTempo = findViewById(R.id.txtCronometro)
        val botaoIniciar = findViewById<Button>(R.id.btnIniciar)
        val botaoParar = findViewById<Button>(R.id.btnEncerrar)
        val botaoExportar = findViewById<Button>(R.id.btnBaixar)

        textoStatus.text = "Situação: Aguardando início"

        botaoIniciar.setOnClickListener {
            requisitarPermissaoLocalizacao.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION))
            tempoInicio = System.currentTimeMillis()
            emAndamento = true
            agendador.post(contadorTempo)
            textoTempo.setTextColor(ContextCompat.getColor(this, R.color.verde))
        }

        botaoParar.setOnClickListener {
            pararCaptura()
            emAndamento = false
            agendador.removeCallbacks(contadorTempo)

            val tempoTotal = System.currentTimeMillis() - tempoInicio
            val min = (tempoTotal / 1000) / 60
            val seg = (tempoTotal / 1000) % 60
            textoTempo.text = String.format("Total: %02d:%02d", min, seg)
            textoTempo.setTextColor(ContextCompat.getColor(this, R.color.vermelho))
        }

        botaoExportar.setOnClickListener {
            if (listaLocalizacoes.isEmpty()) {
                Toast.makeText(this, "Nenhuma posição registrada!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val arquivoGpx = construirGpx()
            val gpxFile = salvarArquivoGpx(arquivoGpx)

            if (gpxFile != null) {
                textoStatus.text = "Situação: Arquivo gerado"
                textoStatus.setTextColor(ContextCompat.getColor(this, R.color.azul))
                compartilharGpx(gpxFile)
            }

            textoTempo.text = ""
        }
    }

    private val requisitarPermissaoLocalizacao = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissoes ->
        val concedida = permissoes[android.Manifest.permission.ACCESS_FINE_LOCATION] == true
        if (concedida) {
            iniciarCaptura()
        } else {
            Toast.makeText(this, "Permissão para GPS recusada.", Toast.LENGTH_LONG).show()
        }
    }

    private val escutadorLocalizacao = object : LocationListener {
        override fun onLocationChanged(posicao: Location) {
            listaLocalizacoes.add(posicao)
            Log.d("LOCAL", "Posição: ${posicao.latitude}, ${posicao.longitude}")
        }

        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }

    private fun iniciarCaptura() {
        gerenciadorLocalizacao = getSystemService(LOCATION_SERVICE) as LocationManager

        try {
            gerenciadorLocalizacao.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                1000L,
                0f,
                escutadorLocalizacao
            )
            textoStatus.text = "Situação: Coleta em progresso"
            textoStatus.setTextColor(ContextCompat.getColor(this, R.color.verde))
        } catch (e: SecurityException) {
            Toast.makeText(this, "Sem permissão para localização!", Toast.LENGTH_LONG).show()
        }
    }

    private fun pararCaptura() {
        try {
            gerenciadorLocalizacao.removeUpdates(escutadorLocalizacao)
            textoStatus.text = "Situação: Finalizada"
            textoStatus.setTextColor(ContextCompat.getColor(this, R.color.vermelho))
            Toast.makeText(this, "Captura de dados encerrada.", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Erro ao parar localização.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun construirGpx(): String {
        val gpx = StringBuilder()
        gpx.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        gpx.append("<gpx version=\"1.1\" creator=\"AppGPSModificado\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        gpx.append("<trk>\n<trkseg>\n")

        for (pos in listaLocalizacoes) {
            val horario = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'").apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }.format(java.util.Date(pos.time))

            gpx.append(
                "<trkpt lat=\"${pos.latitude}\" lon=\"${pos.longitude}\">\n" +
                        "<time>$horario</time>\n" +
                        "</trkpt>\n"
            )
        }

        gpx.append("</trkseg>\n</trk>\n</gpx>")
        return gpx.toString()
    }

    private fun salvarArquivoGpx(dadosGpx: String): File? {
        return try {
            val nome = "rota_${System.currentTimeMillis()}.gpx"
            val arquivo = File(getExternalFilesDir(null), nome)
            arquivo.writeText(dadosGpx)
            arquivo
        } catch (e: Exception) {
            Toast.makeText(this, "Falha ao salvar GPX.", Toast.LENGTH_SHORT).show()
            null
        }
    }

    private fun compartilharGpx(arquivo: File) {
        val uri = FileProvider.getUriForFile(
            this,
            "${applicationContext.packageName}.provider",
            arquivo
        )

        val compartilharIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/gpx+xml"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        startActivity(Intent.createChooser(compartilharIntent, "Enviar arquivo GPX"))
    }

    private val contadorTempo = object : Runnable {
        override fun run() {
            if (emAndamento) {
                val tempoAtual = System.currentTimeMillis() - tempoInicio
                val minutos = (tempoAtual / 1000) / 60
                val segundos = (tempoAtual / 1000) % 60
                textoTempo.text = String.format("Andamento: %02d:%02d", minutos, segundos)
                agendador.postDelayed(this, 1000)
            }
        }
    }
}