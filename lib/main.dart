import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

const _channel = MethodChannel('rotation180/shizuku');

void main() => runApp(const ShizukuRotationApp());

class ShizukuRotationApp extends StatelessWidget {
  const ShizukuRotationApp({super.key});

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'Shizuku Rotation',
      theme: ThemeData(useMaterial3: true, colorSchemeSeed: Colors.indigo),
      home: const HomePage(),
    );
  }
}

class HomePage extends StatefulWidget {
  const HomePage({super.key});

  @override
  State<HomePage> createState() => _HomePageState();
}

class _HomePageState extends State<HomePage> with WidgetsBindingObserver {
  Map<dynamic, dynamic>? _status;
  bool _busy = false;
  Timer? _pollTimer;
  bool _refreshing = false;
  bool _pendingEnableAfterSettings = false;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _refresh();
    _startPolling();
  }

  @override
  void dispose() {
    _stopPolling();
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      _startPolling();
      _refresh().then((_) {
        if (mounted) _handleResumeAfterRefresh();
      });
    } else {
      _stopPolling();
    }
  }

  void _startPolling() {
    _pollTimer ??= Timer.periodic(const Duration(seconds: 1), (_) {
      if (!_busy && !_refreshing) _refresh(silent: true);
    });
  }

  void _stopPolling() {
    _pollTimer?.cancel();
    _pollTimer = null;
  }

  Future<void> _refresh({bool silent = false}) async {
    if (_refreshing) return;
    _refreshing = true;
    try {
      final s = await _channel.invokeMapMethod<dynamic, dynamic>('getStatus');
      if (!mounted) return;
      setState(() => _status = s);
    } on PlatformException catch (e) {
      if (!silent) _showError(e);
    } on MissingPluginException catch (e) {
      if (!silent) _showSnack(e.message ?? 'Native bridge unavailable');
    } finally {
      _refreshing = false;
    }
  }

  void _showSnack(String msg) {
    if (!mounted) return;
    ScaffoldMessenger.of(context)
        .showSnackBar(SnackBar(content: Text(msg)));
  }

  void _showError(PlatformException e) =>
      _showSnack('${e.code}: ${e.message ?? ''}');

  Future<void> _run(Future<void> Function() action) async {
    if (_busy) return;
    setState(() => _busy = true);
    try {
      await action();
    } on PlatformException catch (e) {
      if (mounted) _showError(e);
    } on MissingPluginException catch (e) {
      if (mounted) _showSnack(e.message ?? 'Native bridge unavailable');
    } finally {
      if (mounted) setState(() => _busy = false);
      await _refresh();
    }
  }

  Future<void> _handleResumeAfterRefresh() async {
    if (!_pendingEnableAfterSettings) return;
    _pendingEnableAfterSettings = false;
    // Direct fetch avoids the stale status cached before returning from settings.
    Map<dynamic, dynamic>? s;
    try {
      s = await _channel.invokeMapMethod<dynamic, dynamic>('getStatus');
    } on PlatformException catch (e) {
      if (mounted) _showError(e);
      return;
    } on MissingPluginException catch (e) {
      if (mounted) _showSnack(e.message ?? 'Native bridge unavailable');
      return;
    }
    if (!mounted) return;
    setState(() => _status = s);
    if (s?['canWriteSettings'] == true) {
      await _run(() async {
        await _channel.invokeMethod<dynamic>('startRotationService');
      });
    }
  }

  Future<bool> _ensurePermission() async {
    var s = await _channel.invokeMapMethod<dynamic, dynamic>('getStatus');
    if (s?['canWriteSettings'] == true) return true;
    if (s?['shizukuRunning'] == true) {
      try {
        final ok = await _channel.invokeMethod<bool>('requestShizukuPermission');
        if (ok == true) {
          await _channel.invokeMethod<dynamic>('grantViaShizuku');
          s = await _channel.invokeMapMethod<dynamic, dynamic>('getStatus');
          if (s?['canWriteSettings'] == true) return true;
        }
      } on PlatformException {
        // Fall through to the system settings page.
      }
    }
    await _channel.invokeMethod<dynamic>('openWriteSettings');
    return false;
  }

  Future<void> _onGrantPermission() async {
    if (_busy) return;
    await _run(() async {
      await _ensurePermission();
    });
  }

  Future<void> _onToggle(bool wantOn) async {
    if (_busy) return;
    if (!wantOn) {
      await _run(() async {
        await _channel.invokeMethod<dynamic>('stopRotationService');
      });
      return;
    }
    await _run(() async {
      final ok = await _ensurePermission();
      if (!ok) {
        _pendingEnableAfterSettings = true;
        return;
      }
      await _channel.invokeMethod<dynamic>('startRotationService');
    });
  }

  @override
  Widget build(BuildContext context) {
    final s = _status;
    final canWrite = s?['canWriteSettings'] == true;
    final fullActive =
        s?['tileMode'] == 'full' && s?['serviceRunning'] == true;

    return Scaffold(
      appBar: AppBar(title: const Text('Shizuku Rotation')),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          Card(
            child: ListTile(
              leading: Icon(
                canWrite ? Icons.check_circle : Icons.check_circle_outline,
                color: canWrite ? Colors.green : null,
              ),
              title: Text(
                canWrite
                    ? 'Rotation permission granted'
                    : 'Grant rotation permission',
              ),
              onTap: canWrite || _busy ? null : _onGrantPermission,
            ),
          ),
          const SizedBox(height: 12),
          Card(
            child: SwitchListTile(
              title: const Text('Full-rotate (incl. 180°)'),
              value: fullActive,
              onChanged: _busy ? null : _onToggle,
            ),
          ),
        ],
      ),
    );
  }
}
