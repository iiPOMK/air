import 'package:flutter/material.dart';
import 'package:intl/intl.dart';

void main() {
  runApp(const AuraApp());
}

class AuraApp extends StatelessWidget {
  const AuraApp({super.key});

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'Aura | Advanced Air Quality Monitor',
      debugShowCheckedModeBanner: false,
      themeMode: ThemeMode.dark,
      theme: ThemeData(
        brightness: Brightness.dark,
        scaffoldBackgroundColor: const Color(0xFF0F172A),
        fontFamily: 'Roboto', // Fallback for Outfit as we'd need to add it to pubspec
        colorScheme: const ColorScheme.dark(
          primary: Color(0xFF22D3EE),
          secondary: Color(0xFF818CF8),
        ),
      ),
      home: const MonitorPage(),
    );
  }
}

class MonitorPage extends StatefulWidget {
  const MonitorPage({super.key});

  @override
  State<MonitorPage> createState() => _MonitorPageState();
}

class _MonitorPageState extends State<MonitorPage> {
  final TextEditingController _co2Controller = TextEditingController();
  final TextEditingController _humController = TextEditingController();
  final List<AirRecord> _history = [];
  
  String _statusLabel = "READY";
  Color _statusColor = Colors.white60;
  IconData _statusIcon = Icons.radio_button_checked;
  
  final Color primary = const Color(0xFF22D3EE);
  final Color secondary = const Color(0xFF818CF8);

  void _submitData() {
    final String co2Text = _co2Controller.text;
    final String humText = _humController.text;

    if (co2Text.isEmpty || humText.isEmpty) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text("Please fill all fields"),
          backgroundColor: Color(0xFFEF4444),
        ),
      );
      return;
    }

    final int? co2Val = int.tryParse(co2Text);
    if (co2Val == null) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text("Invalid Input: Numbers Only"),
          backgroundColor: Color(0xFFEF4444),
        ),
      );
      return;
    }

    setState(() {
      if (co2Val < 600) {
        _statusLabel = "EXCELLENT";
        _statusColor = const Color(0xFF10B981);
        _statusIcon = Icons.check_circle_outline;
      } else if (co2Val < 1000) {
        _statusLabel = "MODERATE";
        _statusColor = const Color(0xFFF59E0B);
        _statusIcon = Icons.wb_cloudy_outlined;
      } else {
        _statusLabel = "DANGEROUS";
        _statusColor = const Color(0xFFEF4444);
        _statusIcon = Icons.error_outline;
      }

      final String time = DateFormat('HH:mm:ss').format(DateTime.now());
      _history.insert(0, AirRecord(
        co2: co2Val,
        humidity: humText,
        status: _statusLabel,
        color: _statusColor,
        icon: _statusIcon,
        time: time,
      ));

      _co2Controller.clear();
      _humController.clear();
    });
  }

  void _clearStats() {
    setState(() {
      _history.clear();
      _statusLabel = "READY";
      _statusColor = Colors.white60;
      _statusIcon = Icons.radio_button_checked;
    });
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(
        content: const Text("Statistics Cleared"),
        backgroundColor: primary,
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      body: Container(
        decoration: const BoxDecoration(
          gradient: LinearGradient(
            begin: Alignment.topLeft,
            end: Alignment.bottomRight,
            colors: [Color(0xFF0F172A), Color(0xFF1E293B)],
          ),
        ),
        child: SafeArea(
          child: SingleChildScrollView(
            padding: const EdgeInsets.symmetric(horizontal: 30),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                const SizedBox(height: 50),
                Text(
                  "AURA",
                  style: TextStyle(
                    fontSize: 12,
                    fontWeight: FontWeight.w900,
                    color: primary,
                    letterSpacing: 4,
                  ),
                ),
                const Text(
                  "Environmental Monitor",
                  style: TextStyle(
                    fontSize: 28,
                    fontWeight: FontWeight.bold,
                    color: Colors.white,
                  ),
                ),
                const SizedBox(height: 40),
                
                // Status Container
                AnimatedContainer(
                  duration: const Duration(milliseconds: 500),
                  padding: const EdgeInsets.all(30),
                  decoration: BoxDecoration(
                    color: _statusColor.withOpacity(0.1),
                    borderRadius: BorderRadius.circular(20),
                    border: Border.all(color: _statusColor.withOpacity(0.5), width: 2),
                  ),
                  child: Row(
                    mainAxisAlignment: MainAxisAlignment.center,
                    children: [
                      Icon(_statusIcon, size: 30, color: _statusColor),
                      const SizedBox(width: 20),
                      Container(width: 1, height: 30, color: Colors.white10),
                      const SizedBox(width: 20),
                      Text(
                        _statusLabel,
                        style: TextStyle(
                          fontSize: 22,
                          fontWeight: FontWeight.bold,
                          color: _statusColor,
                        ),
                      ),
                    ],
                  ),
                ),
                
                const SizedBox(height: 30),
                
                // Inputs
                TextField(
                  controller: _co2Controller,
                  keyboardType: TextInputType.number,
                  decoration: InputDecoration(
                    labelText: "CO2 Level (ppm)",
                    prefixIcon: const Icon(Icons.air_rounded),
                    filled: true,
                    fillColor: const Color(0xFF1E293B),
                    border: OutlineInputBorder(
                      borderRadius: BorderRadius.circular(15),
                      borderSide: BorderSide.none,
                    ),
                    focusedBorder: OutlineInputBorder(
                      borderRadius: BorderRadius.circular(15),
                      borderSide: BorderSide(color: primary),
                    ),
                  ),
                ),
                const SizedBox(height: 15),
                TextField(
                  controller: _humController,
                  keyboardType: TextInputType.number,
                  decoration: InputDecoration(
                    labelText: "Humidity (%)",
                    prefixIcon: const Icon(Icons.water_drop_rounded),
                    filled: true,
                    fillColor: const Color(0xFF1E293B),
                    border: OutlineInputBorder(
                      borderRadius: BorderRadius.circular(15),
                      borderSide: BorderSide.none,
                    ),
                    focusedBorder: OutlineInputBorder(
                      borderRadius: BorderRadius.circular(15),
                      borderSide: BorderSide(color: secondary),
                    ),
                  ),
                ),
                
                const SizedBox(height: 25),
                
                // Submit Button
                InkWell(
                  onTap: _submitData,
                  borderRadius: BorderRadius.circular(15),
                  child: Container(
                    height: 55,
                    decoration: BoxDecoration(
                      borderRadius: BorderRadius.circular(15),
                      gradient: LinearGradient(colors: [primary, secondary]),
                    ),
                    alignment: Alignment.center,
                    child: const Text(
                      "SUBMIT DATA",
                      style: TextStyle(
                        fontWeight: FontWeight.bold,
                        color: Color(0xFF0F172A),
                      ),
                    ),
                  ),
                ),
                
                Center(
                  child: TextButton(
                    onPressed: _clearStats,
                    child: const Text(
                      "Clear statistics",
                      style: TextStyle(color: Color(0xFF94A3B8), fontSize: 14),
                    ),
                  ),
                ),
                
                const Divider(height: 30, color: Colors.white10),
                
                const Text(
                  "LIVE FEED",
                  style: TextStyle(
                    fontSize: 12,
                    fontWeight: FontWeight.w700,
                    color: Color(0xFF64748B),
                    letterSpacing: 2,
                  ),
                ),
                const SizedBox(height: 10),
                
                // History List
                ListView.builder(
                  shrinkWrap: true,
                  physics: const NeverScrollableScrollPhysics(),
                  itemCount: _history.length,
                  itemBuilder: (context, index) {
                    final record = _history[index];
                    return Container(
                      margin: const EdgeInsets.only(bottom: 10),
                      decoration: BoxDecoration(
                        color: const Color(0xFF1E293B),
                        borderRadius: BorderRadius.circular(12),
                      ),
                      child: ListTile(
                        leading: Icon(record.icon, color: record.color),
                        title: Text(
                          "CO2: ${record.co2} ppm | Hum: ${record.humidity}%",
                          style: const TextStyle(fontWeight: FontWeight.w600, fontSize: 14),
                        ),
                        subtitle: Text(
                          "Recorded at ${record.time}",
                          style: const TextStyle(fontSize: 12, color: Color(0xFF94A3B8)),
                        ),
                        trailing: Text(
                          record.status,
                          style: TextStyle(
                            color: record.color,
                            fontSize: 11,
                            fontWeight: FontWeight.bold,
                          ),
                        ),
                      ),
                    );
                  },
                ),
                const SizedBox(height: 30),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class AirRecord {
  final int co2;
  final String humidity;
  final String status;
  final Color color;
  final IconData icon;
  final String time;

  AirRecord({
    required this.co2,
    required this.humidity,
    required this.status,
    required this.color,
    required this.icon,
    required this.time,
  });
}
