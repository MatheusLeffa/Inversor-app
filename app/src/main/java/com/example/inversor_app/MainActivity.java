package com.example.inversor_app;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Log;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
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

    // O PDF diz que o POST tem 4 campos: {TECLAS;POT;DI;AI}
    // Mas o simulador do professor (GitHub) espera os 8 campos: {DISPLAY;LEDS;TECLAS;POT;DI;DO;AO;AI}
    // true = testando no simulador | false = inversor real
    private static final boolean USANDO_SIMULADOR = true;

    // PDF, item 2: "Bit '0' led ligado". Se os LEDs ficarem invertidos no teste, troque para '1'
    private static final char LED_LIGADO = '0';

    private static final String TECLAS_SOLTAS = "00000000";

    // ===================== ESTADO =====================

    private InversorApi api;
    private EstadoInversor estado = new EstadoInversor(); // último valor lido no GET
    private boolean leituraEmAndamento = false;
    private boolean atualizandoControles = false;
    private int potenciometro = 0; // 0..255
    private String ultimaTecla = TECLAS_SOLTAS;

    // ===================== VIEWS =====================

    private TextView txtStatus, txtDisplay, txtPotenciometro, txtDo, txtAo, txtAi;
    private Button btnConfigIp, btnSync;
    private View ledHz, ledA, ledV, ledRun, ledLocal, ledFwd, ledTune, ledDo;
    private ImageView imgKnob;
    private ProgressBar barAo;
    private SeekBar seekAi;
    private SwitchCompat swDi1, swDi2, swDi3, swDi4;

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
        configurarIp();
        configurarPotenciometro();
        configurarBornes();
        atualizarKnob();

        // Faz o GET inicial apenas ao abrir o aplicativo
        lerInversor();
    }

    private void ligarViews() {
        txtStatus = findViewById(R.id.txt_status);
        btnSync = findViewById(R.id.btn_sync);
        btnConfigIp = findViewById(R.id.btn_config_ip);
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

    // ===================== CONFIGURAÇÃO DE IP =====================

    private void configurarIp() {
        String ipSalvo = getSharedPreferences("inversor_prefs", MODE_PRIVATE)
                .getString("base_url", "http://10.0.2.2:8080");
        aplicarNovoIp(ipSalvo, false);

        btnConfigIp.setOnClickListener(v -> abrirModalIp());
        btnSync.setOnClickListener(v -> {
            leituraEmAndamento = false;
            txtStatus.setText("Sincronizando...");
            txtStatus.setTextColor(0xFFFFC107);
            lerInversor();
        });
    }

    private void abrirModalIp() {
        EditText edtIp = new EditText(this);
        edtIp.setSingleLine(true);
        edtIp.setHint("Ex: 10.0.2.2:8080 ou 192.168.4.1");
        String atual = RetroFitClient.getBaseUrl().replace("http://", "").replace("https://", "");
        edtIp.setText(atual);
        edtIp.setSelection(edtIp.getText().length());

        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        edtIp.setPadding(pad, pad, pad, pad);

        new AlertDialog.Builder(this)
                .setTitle("Endereço IP do Inversor")
                .setMessage("Digite o IP e porta da API (ex: 10.0.2.2:8080 para emulador):")
                .setView(edtIp)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Salvar", (dialog, which) -> {
                    String digitado = edtIp.getText().toString().trim();
                    if (!digitado.isEmpty()) {
                        aplicarNovoIp(digitado, true);
                    }
                })
                .show();
    }

    private void aplicarNovoIp(String novoIp, boolean reconectarAgora) {
        try {
            RetroFitClient.setBaseUrl(novoIp);
            api = RetroFitClient.getInversorApi();
            String urlFormatada = RetroFitClient.getBaseUrl();
            getSharedPreferences("inversor_prefs", MODE_PRIVATE)
                    .edit()
                    .putString("base_url", urlFormatada)
                    .apply();

            String exibicao = urlFormatada.replace("http://", "").replace("https://", "");
            btnConfigIp.setText("IP: " + exibicao);

            if (reconectarAgora) {
                leituraEmAndamento = false;
                txtStatus.setText("Conectando...");
                txtStatus.setTextColor(0xFFFFC107);
                lerInversor();
            }
        } catch (Exception e) {
            Toast.makeText(this, "Endereço IP inválido", Toast.LENGTH_SHORT).show();
        }
    }

    // ===================== 3. TECLAS =====================

    // Chamado pelo android:onClick dos 8 botões. A posição do bit vem do android:tag.
    // Ordem: [RUN, STOP/RST, PRG/ESC, ^, DATA/ENT, QUICK/JOG, v, >>/SHIFT]
    public void onTecla(View view) {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        int posicao = Integer.parseInt(view.getTag().toString());

        char[] bits = TECLAS_SOLTAS.toCharArray();
        bits[posicao] = '1'; // só 1 tecla por vez
        ultimaTecla = new String(bits);

        // Envia apenas 1 vez o POST com a tecla pressionada
        enviar(ultimaTecla);
    }

    // ===================== 4. POTENCIÔMETRO =====================

    private void configurarPotenciometro() {
        View area = findViewById(R.id.area_potenciometro);
        area.setOnClickListener(v -> abrirModalPotenciometro());
        txtPotenciometro.setOnClickListener(v -> abrirModalPotenciometro());
    }

    @SuppressLint("ClickableViewAccessibility")
    private void abrirModalPotenciometro() {
        View viewModal = LayoutInflater.from(this).inflate(R.layout.dialog_potenciometro, null);
        View areaModal = viewModal.findViewById(R.id.modal_area_potenciometro);
        ImageView imgKnobModal = viewModal.findViewById(R.id.modal_img_knob);
        EditText edtPotModal = viewModal.findViewById(R.id.modal_edt_potenciometro);
        Button btnCancelar = viewModal.findViewById(R.id.btn_cancelar_pot);
        Button btnSalvar = viewModal.findViewById(R.id.btn_salvar_pot);

        final int[] valorTemp = {potenciometro};
        final boolean[] atualizandoInterno = {false};

        // Inicializa o modal com o valor atual do potenciômetro
        imgKnobModal.setRotation(-135 + valorTemp[0] * 270f / 255);
        edtPotModal.setText(String.valueOf(valorTemp[0]));
        edtPotModal.setSelection(edtPotModal.getText().length());

        // Permite girar o potenciômetro maior com o dedo no modal
        areaModal.setOnTouchListener((v, event) -> {
            v.getParent().requestDisallowInterceptTouchEvent(true);

            float dx = event.getX() - v.getWidth() / 2f;
            float dy = v.getHeight() / 2f - event.getY();
            double angulo = Math.toDegrees(Math.atan2(dx, dy));
            angulo = Math.max(-135, Math.min(135, angulo));

            valorTemp[0] = (int) Math.round((angulo + 135) / 270.0 * 255);
            imgKnobModal.setRotation(-135 + valorTemp[0] * 270f / 255);

            atualizandoInterno[0] = true;
            edtPotModal.setText(String.valueOf(valorTemp[0]));
            edtPotModal.setSelection(edtPotModal.getText().length());
            atualizandoInterno[0] = false;
            return true;
        });

        // Permite digitar o número (0..255) e gira o potenciômetro do modal em tempo real
        edtPotModal.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) { }

            @Override
            public void afterTextChanged(Editable s) {
                if (atualizandoInterno[0]) {
                    return;
                }
                String texto = s.toString().trim();
                if (texto.isEmpty()) {
                    valorTemp[0] = 0;
                    imgKnobModal.setRotation(-135f);
                    return;
                }
                try {
                    int digitado = Integer.parseInt(texto);
                    if (digitado > 255) {
                        digitado = 255;
                        atualizandoInterno[0] = true;
                        edtPotModal.setText("255");
                        edtPotModal.setSelection(edtPotModal.getText().length());
                        atualizandoInterno[0] = false;
                    } else if (digitado < 0) {
                        digitado = 0;
                    }
                    valorTemp[0] = digitado;
                    imgKnobModal.setRotation(-135 + valorTemp[0] * 270f / 255);
                } catch (NumberFormatException ignored) {
                }
            }
        });

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(viewModal)
                .setCancelable(true)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        btnCancelar.setOnClickListener(v -> dialog.dismiss());

        btnSalvar.setOnClickListener(v -> {
            potenciometro = valorTemp[0];
            atualizarKnob();
            enviar(ultimaTecla);
            dialog.dismiss();
        });

        dialog.show();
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
                    enviar(ultimaTecla);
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
                enviar(ultimaTecla); // só manda quando solta o dedo
            }
        });

        // Permite clicar no valor de AI para digitar um número exato (0..255)
        txtAi.setOnClickListener(v -> abrirModalAi());
    }

    private void abrirModalAi() {
        EditText edtAi = new EditText(this);
        edtAi.setSingleLine(true);
        edtAi.setInputType(InputType.TYPE_CLASS_NUMBER);
        edtAi.setFilters(new InputFilter[]{new InputFilter.LengthFilter(3)});
        edtAi.setHint("0 - 255");
        edtAi.setText(String.valueOf(seekAi.getProgress()));
        edtAi.setSelection(edtAi.getText().length());

        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        edtAi.setPadding(pad, pad, pad, pad);

        new AlertDialog.Builder(this)
                .setTitle("Entrada Analógica (AI)")
                .setMessage("Digite um valor entre 0 e 255:")
                .setView(edtAi)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Salvar", (dialog, which) -> {
                    String texto = edtAi.getText().toString().trim();
                    int valor = 0;
                    if (!texto.isEmpty()) {
                        try {
                            valor = Math.max(0, Math.min(255, Integer.parseInt(texto)));
                        } catch (NumberFormatException ignored) {
                        }
                    }
                    atualizandoControles = true;
                    seekAi.setProgress(valor);
                    txtAi.setText(String.valueOf(valor));
                    atualizandoControles = false;
                    enviar(ultimaTecla);
                })
                .show();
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

    private void enviar(String teclas) {
        String corpo = montarCorpo(teclas);
        Log.i(TAG, "POST " + corpo);

        api.escrever(corpo).enqueue(new Callback<Void>() {
            @Override
            public void onResponse(Call<Void> call, Response<Void> response) {
                if (response.isSuccessful()) {
                    lerInversor(); // atualiza o visor logo depois do comando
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
        // 1. Display (substitui espaços por '!' na fonte DSEG14 para manter alinhamento dos dígitos)
        String textoDisplay = estado.getDisplay() != null ? estado.getDisplay() : "";
        txtDisplay.setText(textoDisplay);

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

        // Atualiza os controles com os valores vindos do GET
        sincronizarControles();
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
        ultimaTecla = estado.getTeclas();

        atualizandoControles = false;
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