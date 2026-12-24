/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.runtime.Composable

@Composable
internal actual fun reducedMotion(): Boolean = prefersReducedMotion()

private fun prefersReducedMotion(): Boolean = js("window.matchMedia('(prefers-reduced-motion: reduce)').matches")

@Composable
internal actual fun isReleaseBuild(): Boolean = false

internal actual val isPhone: Boolean = false

internal actual val hasBackgroundThreads: Boolean = false

internal actual val hasSystemFonts: Boolean = false

internal actual fun localeData(tag: String): LocaleData = webLocaleData(askIntl(tag))

// The pattern of a date comes from a sample date: each part gives its letter, and the text between stays.
// The function inside has other names than this one: Kotlin/JS gives a name that both use a new name on the outside only.
private fun askIntl(tag: String): String = js(
    """
    (function(language) {
        // Kotlin/JS writes a call right after "new X()" wrong, so each formatter comes from a function.
        var number = function(options) { return new Intl.NumberFormat(language, options); };
        var parts = number().formatToParts(-1234567.5);
        var part = function(type) { var p = parts.find(function(x) { return x.type === type; }); return p ? p.value : ''; };
        var date = new Date(Date.UTC(2026, 3, 6));
        var letters = { day: 'd', year: 'y', relatedYear: 'y' };
        var format = function(options) {
            options.timeZone = 'UTC'; options.calendar = 'gregory';
            return new Intl.DateTimeFormat(language, options);
        };
        var pattern = function(options) {
            return format(options).formatToParts(date).map(function(p) {
                // Japanese has a number here, and the word for month is in the text after it.
                if (p.type === 'month') return /^[0-9]+$/.test(p.value) ? 'M' : 'MMM';
                return letters[p.type] || (p.type === 'literal' ? "'" + p.value.split("'").join("''") + "'" : '');
            }).join('');
        };
        var money = number({ style: 'currency', currency: 'EUR' }).formatToParts(1).map(function(p) {
            return p.type === 'currency' ? '\u00a4' : p.type === 'integer' ? '#' : p.type === 'literal' ? p.value : '';
        }).join('');
        var digits = '';
        for (var i = 0; i < 10; i++) digits += number().format(i);
        var months = [];
        var standalone = [];
        for (var m = 0; m < 12; m++) {
            var day = new Date(Date.UTC(2026, m, 6));
            var name = format({ month: 'short', day: 'numeric' }).formatToParts(day).find(function(x) { return x.type === 'month'; });
            months.push(name && !/^[0-9]+$/.test(name.value) ? name.value : format({ month: 'short' }).format(day));
            // The form that this language uses next to a year, without a day.
            var own = format({ month: 'short', year: 'numeric' }).formatToParts(day).find(function(x) { return x.type === 'month'; });
            standalone.push(own && !/^[0-9]+$/.test(own.value) ? own.value : months[m]);
        }
        return [part('decimal'), part('group'), part('minusSign'), number({ style: 'percent' }).format(0.25), digits, months.join('|'),
            pattern({ month: 'short', day: 'numeric' }), pattern({ year: 'numeric', month: 'short' }).replace('MMM', 'LLL'), pattern({ year: 'numeric', month: 'short', day: 'numeric' }), money, standalone.join('|')
        ].join('\n');
    })(tag)
    """,
)
