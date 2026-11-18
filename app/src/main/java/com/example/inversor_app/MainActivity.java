package com.example.inversor_app;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.inversor_app.model.EstadoInversor;
import com.example.inversor_app.service.InversorApi;
import com.example.inversor_app.service.RetroFitClient;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "Inversor";

    // ===================== CONFIGURAÇÕES =====================

    // De quanto em quanto tempo o app lê o inversor (GET)
    private static final long INTERVALO_LEITURA_MS = 500;

    // Quanto tempo a tecla fica "apertada" antes de mandar ela solta
    private static final long TEMPO_TECLA_MS = 200;

    // O PDF diz que o POST tem 4 campos: {TECLAS;POT;DI;AI}
    // Mas o simulador do professor (GitHub) espera os 8 campos: {DISPLAY;LEDS;TECLAS;POT;DI;DO;AO;AI}
    // true = testando no simulador | false = inversor real
    private static final boolean USANDO_SIMULADOR = true;

    // PDF, item 2: "Bit '0' led ligado". Se os LEDs ficarem invertidos no teste, troque para '1'
    private static final char LED_LIGADO = '0';

    private static final String TECLAS_SOLTAS = "00000000";

    // ===================== ESTADO =====================

    private InversorApi api;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private EstadoInversor estado = new EstadoInversor(); // último valor lido no GET
    private boolean leituraEmAndamento = false;
    private boolean controlesSincronizados = false;
    private boolean atualizandoControles = false;
    private int potenciometro = 0; // 0..255

    // ===================== VIEWS =====================

    private TextView txtStatus, txtDisplay, txtPotenciometro, txtDo, txtAo, txtAi;
    private View ledHz, ledA, ledV, ledRun, ledLocal, ledFwd, ledTune, ledDo;
    private ImageView imgKnob;
    private ProgressBar barAo;
    private SeekBar seekAi;
    private SwitchCompat swDi1, swDi2, swDi3, swDi4;

    // Repete a leitura (GET) a cada INTERVALO_LEITURA_MS
    private final Runnable leituraPeriodica = new Runnable() {
        @Override
        public void run() {
            lerInversor();
            handler.postDelayed(this, INTERVALO_LEITURA_MS);
        }
    };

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

        api = RetroFitClient.getInversorApi();

        ligarViews();
        configurarPotenciometro();
        configurarBornes();
        atualizarKnob();
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(leituraPeriodica); // começa a ler quando a tela aparece
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(leituraPeriodica); // para de ler quando sai da tela
    }

    private void ligarViews() {
        txtStatus = findViewById(R.id.txt_status);
        txtDisplay = findViewById(R.id.txt_display);
        txtPotenciometro = findViewById(R.id.txt_potenciometro);
        txtDo = findViewById(R.id.txt_do);
        txtAo = findViewById(R.id.txt_ao);
        txtAi = findViewById(R.id.txt_ai);

        ledHz = findViewById(R.id.led_hz);
        ledA = findViewById(R.id.led_a);
        ledV = findViewById(R.id.led_v);
        ledRun = findViewById(R.id.led_run);
        ledLocal = findViewById(R.id.led_local);
        ledFwd = findViewById(R.id.led_fwd);
        ledTune = findViewById(R.id.led_tune);
        ledDo = findViewById(R.id.led_do);

        imgKnob = findViewById(R.id.img_knob);
        barAo = findViewById(R.id.bar_ao);
        seekAi = findViewById(R.id.seek_ai);

        swDi1 = findViewById(R.id.sw_di1);
        swDi2 = findViewById(R.id.sw_di2);
        swDi3 = findViewById(R.id.sw_di3);
        swDi4 = findViewById(R.id.sw_di4);
    }

    // ===================== 3. TECLAS =====================

    // Chamado pelo android:onClick dos 8 botões. A posição do bit vem do android:tag.
    // Ordem: [RUN, STOP/RST, PRG/ESC, ^, DATA/ENT, QUICK/JOG, v, >>/SHIFT]
    public void onTecla(View view) {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        int posicao = Integer.parseInt(view.getTag().toString());

        char[] bits = TECLAS_SOLTAS.toCharArray();
        bits[posicao] = '1'; // só 1 tecla por vez

        // "Aperta" a tecla e, quando o inversor responder, "solta" ela
        enviar(new String(bits), this::soltarTecla);
    }

    private void soltarTecla() {
        handler.postDelayed(() -> enviar(TECLAS_SOLTAS, null), TEMPO_TECLA_MS);
    }

    // ===================== 4. POTENCIÔMETRO =====================

    @SuppressLint("ClickableViewAccessibility")
    private void configurarPotenciometro() {
        View area = findViewById(R.id.area_potenciometro);
        area.setOnTouchListener((v, event) -> {
            // Não deixa a tela rolar enquanto gira o botão
            v.getParent().requestDisallowInterceptTouchEvent(true);

            // Ângulo do dedo em volta do centro: 0° = cima, +90° = direita, -90° = esquerda
            float dx = event.getX() - v.getWidth() / 2f;
            float dy = v.getHeight() / 2f - event.getY();
            double angulo = Math.toDegrees(Math.atan2(dx, dy));
            angulo = Math.max(-135, Math.min(135, angulo)); // o botão gira 270°

            potenciometro = (int) Math.round((angulo + 135) / 270.0 * 255);
            atualizarKnob();

            if (event.getAction() == MotionEvent.ACTION_UP) {
                enviar(TECLAS_SOLTAS, null); // só manda quando solta o dedo
            }
            return true;
        });
    }

    private void atualizarKnob() {
        imgKnob.setRotation(-135 + potenciometro * 270f / 255);
        txtPotenciometro.setText(String.valueOf(potenciometro));
    }

    // ===================== 5 e 8. BORNES (DI e AI) =====================

    private void configurarBornes() {
        SwitchCompat[] chaves = {swDi1, swDi2, swDi3, swDi4};
        for (SwitchCompat chave : chaves) {
            chave.setOnCheckedChangeListener((botao, ligado) -> {
                if (!atualizandoControles) {
                    enviar(TECLAS_SOLTAS, null);
                }
            });
        }

        seekAi.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int valor, boolean doUsuario) {
                txtAi.setText(String.valueOf(valor));
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) { }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                enviar(TECLAS_SOLTAS, null); // só manda quando solta o dedo
            }
        });
    }

    private String entradasDigitais() {
        return (swDi1.isChecked() ? "1" : "0")
                + (swDi2.isChecked() ? "1" : "0")
                + (swDi3.isChecked() ? "1" : "0")
                + (swDi4.isChecked() ? "1" : "0");
    }

    // ===================== ESCRITA (POST) =====================

    private String montarCorpo(String teclas) {
        int ai = seekAi.getProgress();

        if (USANDO_SIMULADOR) {
            // Devolve display/leds/DO/AO que leu por último para o simulador não apagar
            return "{" + estado.getDisplay() + ";" + estado.getLeds() + ";" + teclas + ";"
                    + potenciometro + ";" + entradasDigitais() + ";" + estado.getSaidaDigital() + ";"
                    + estado.getSaidaAnalogica() + ";" + ai + "}";
        }

        // Inversor real (formato do PDF)
        return "{" + teclas + ";" + potenciometro + ";" + entradasDigitais() + ";" + ai + "}";
    }

    private void enviar(String teclas, Runnable depoisDeEnviar) {
        String corpo = montarCorpo(teclas);
        Log.i(TAG, "POST " + corpo);

        api.escrever(corpo).enqueue(new Callback<Void>() {
            @Override
            public void onResponse(Call<Void> call, Response<Void> response) {
                if (response.isSuccessful()) {
                    lerInversor(); // atualiza o visor logo depois do comando
                    if (depoisDeEnviar != null) {
                        depoisDeEnviar.run();
                    }
                } else {
                    Log.e(TAG, "POST recusado: " + response.code());
                    Toast.makeText(MainActivity.this,
                            "Inversor recusou o comando (" + response.code() + ")",
                            Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onFailure(Call<Void> call, Throwable t) {
                Log.e(TAG, "Erro no POST: " + t.getMessage());
                Toast.makeText(MainActivity.this, "Falha ao enviar comando", Toast.LENGTH_SHORT).show();
            }
        });
    }

    // ===================== LEITURA (GET) =====================

    private void lerInversor() {
        if (leituraEmAndamento) {
            return; // ainda esperando a resposta anterior
        }
        leituraEmAndamento = true;

        api.ler().enqueue(new Callback<String>() {
            @Override
            public void onResponse(Call<String> call, Response<String> response) {
                leituraEmAndamento = false;

                if (!response.isSuccessful() || response.body() == null) {
                    mostrarStatus(false, "Erro na leitura (" + response.code() + ")");
                    return;
                }

                try {
                    estado = EstadoInversor.fromTexto(response.body());
                    atualizarTela();
                    mostrarStatus(true, "Conectado");
                } catch (Exception e) {
                    Log.e(TAG, "Resposta inválida: " + response.body());
                    mostrarStatus(false, "Resposta inválida do inversor");
                }
            }

            @Override
            public void onFailure(Call<String> call, Throwable t) {
                leituraEmAndamento = false;
                Log.e(TAG, "Erro no GET: " + t.getMessage());
                mostrarStatus(false, "Sem conexão com o inversor");
            }
        });
    }

    private void atualizarTela() {
        // 1. Display
        txtDisplay.setText(estado.getDisplay());

        // 2. LEDs: [Hz, A, V, RUN, LOCAL/REMOT, FWD/REV, TUNE/TC]
        String leds = estado.getLeds();
        acenderLed(ledHz, leds, 0);
        acenderLed(ledA, leds, 1);
        acenderLed(ledV, leds, 2);
        acenderLed(ledRun, leds, 3);
        acenderLed(ledLocal, leds, 4);
        acenderLed(ledFwd, leds, 5);
        acenderLed(ledTune, leds, 6);

        // 6. Saída digital DO (1 = ligada)
        boolean doLigada = estado.getSaidaDigital().equals("1");
        ledDo.setBackgroundResource(doLigada ? R.drawable.led_on : R.drawable.led_off);
        txtDo.setText(doLigada ? "Ligada" : "Desligada");

        // 7. Saída analógica AO (0..4095)
        barAo.setProgress(estado.getSaidaAnalogica());
        txtAo.setText(String.valueOf(estado.getSaidaAnalogica()));

        // Na 1ª leitura, coloca nos controles os valores que já estão no inversor
        if (!controlesSincronizados) {
            sincronizarControles();
        }
    }

    private void sincronizarControles() {
        atualizandoControles = true; // evita que os listeners façam POST agora

        potenciometro = estado.getPotenciometro();
        atualizarKnob();

        String di = estado.getEntradasDigitais();
        swDi1.setChecked(bitLigado(di, 0));
        swDi2.setChecked(bitLigado(di, 1));
        swDi3.setChecked(bitLigado(di, 2));
        swDi4.setChecked(bitLigado(di, 3));

        seekAi.setProgress(estado.getEntradaAnalogica());

        atualizandoControles = false;
        controlesSincronizados = true;
    }

    private void acenderLed(View led, String bits, int posicao) {
        boolean ligado = posicao < bits.length() && bits.charAt(posicao) == LED_LIGADO;
        led.setBackgroundResource(ligado ? R.drawable.led_on : R.drawable.led_off);
    }

    private boolean bitLigado(String bits, int posicao) {
        return posicao < bits.length() && bits.charAt(posicao) == '1';
    }

    private void mostrarStatus(boolean conectado, String mensagem) {
        txtStatus.setText(mensagem);
        txtStatus.setTextColor(conectado ? 0xFF66BB6A : 0xFFFF5252);
    }
}