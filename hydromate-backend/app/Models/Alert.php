<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Model;

/** D87: something about a tower that needs attention, open until the condition clears. */
class Alert extends Model
{
    public const TYPES = ['out_of_range', 'sensor_invalid', 'low_level', 'dosing_fault', 'offline'];

    protected $fillable = ['device_id', 'type', 'variable', 'value', 'limit_min', 'limit_max', 'detail', 'status',
        'opened_at', 'closed_at', 'notified_at', 'measurement_id'];

    protected $casts = ['value' => 'float', 'limit_min' => 'float', 'limit_max' => 'float',
        'opened_at' => 'immutable_datetime', 'closed_at' => 'immutable_datetime', 'notified_at' => 'immutable_datetime'];

    private const VARIABLES = ['ph' => 'pH', 'tds_ppm' => 'TDS', 'temperature_c' => 'temperatura del agua',
        'light_lux' => 'luz', 'water_present' => 'flotador de nivel'];

    /** Short Spanish text for the app list and the push notification. */
    public function title(): string
    {
        $variable = self::VARIABLES[$this->variable] ?? $this->variable;
        return match ($this->type) {
            'out_of_range' => ($variable === 'pH' ? 'pH' : ucfirst($variable)).' fuera de rango',
            'sensor_invalid' => 'Sensor de '.$variable.' con lectura inválida',
            'low_level' => 'Nivel de agua bajo: bomba detenida',
            'dosing_fault' => 'Falla de dosificación',
            'offline' => 'Torre sin conexión',
            default => 'Alerta',
        };
    }

    public function message(): string
    {
        $unit = ['ph' => '', 'tds_ppm' => ' ppm', 'temperature_c' => ' °C', 'light_lux' => ' lx'][$this->variable] ?? '';
        $fmt = fn (?float $v) => $v === null ? '—' : rtrim(rtrim(number_format($v, 2, '.', ''), '0'), '.');
        return match ($this->type) {
            'out_of_range' => 'Valor '.$fmt($this->value).$unit.'; rango '.$fmt($this->limit_min).'–'.$fmt($this->limit_max).$unit.'.',
            'sensor_invalid' => 'La torre marcó la lectura como inválida. Revisa la sonda y su conexión.',
            'low_level' => 'La torre apagó la bomba para protegerla. Rellena el depósito; arranca sola al detectar agua.',
            'dosing_fault' => 'Código '.($this->detail ?? '—').'. Se revisa y se borra en el equipo (DOSE RESET).',
            'offline' => 'No llegan lecturas desde hace más de '.($this->detail ?? '?').' min. Revisa la corriente y el Wi-Fi.',
            default => '',
        };
    }

    public function toApi(): array
    {
        return ['id' => $this->id, 'device_id' => $this->device_id, 'type' => $this->type, 'variable' => $this->variable,
            'value' => $this->value, 'limit_min' => $this->limit_min, 'limit_max' => $this->limit_max,
            'detail' => $this->detail, 'status' => $this->status, 'title' => $this->title(), 'message' => $this->message(),
            'opened_at' => $this->opened_at, 'closed_at' => $this->closed_at, 'notified' => $this->notified_at !== null];
    }
}
