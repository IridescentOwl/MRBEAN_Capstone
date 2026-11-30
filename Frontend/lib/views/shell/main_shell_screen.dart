import 'package:flutter/material.dart';
import 'package:mrbean_disaster_management/core/services/auth_service.dart';
import 'package:mrbean_disaster_management/views/guide/guide_screen.dart';
import 'package:mrbean_disaster_management/views/home/home_screen.dart';
import 'package:mrbean_disaster_management/views/home/rescuer_home_screen.dart';
import 'package:mrbean_disaster_management/views/map/map_screen.dart';
import 'package:mrbean_disaster_management/views/profile/profile_screen.dart';
import 'package:mrbean_disaster_management/core/constants/app_colors.dart';

class MainShell extends StatefulWidget {
  const MainShell({super.key});

  @override
  State<MainShell> createState() => _MainShellState();
}

class _MainShellState extends State<MainShell> {
  int _currentIndex = 0;
  String _userRole = 'survivor';
  final AuthService _authService = AuthService();
  bool _isLoading = true;

  @override
  void initState() {
    super.initState();
    _loadUserRole();
  }

  Future<void> _loadUserRole() async {
    final role = await _authService.getUserRole();
    setState(() {
      _userRole = role;
      _isLoading = false;
    });
  }

  @override
  Widget build(BuildContext context) {
    if (_isLoading) {
      return const Scaffold(
        backgroundColor: AppColors.background,
        body: Center(child: CircularProgressIndicator(color: AppColors.primaryRed)),
      );
    }

    final bool isRescuer = _userRole == 'rescuer';
    final bool isSurvivor = _userRole == 'survivor';

    final List<Widget> screens = [
      if (isSurvivor) HomeScreen(),
      if (isRescuer) RescuerHomeScreen(),
      if (isSurvivor) GuideScreen(),
      if (isRescuer) RescuerMapScreen(),
      const ProfileScreen(),
    ];

    final List<BottomNavigationBarItem> navItems = [
      const BottomNavigationBarItem(icon: Icon(Icons.home), label: 'Home'),
      if (isSurvivor) const BottomNavigationBarItem(icon: Icon(Icons.menu_book), label: 'Guides'),
      if (isRescuer) const BottomNavigationBarItem(icon: Icon(Icons.map), label: 'Maps'),
      const BottomNavigationBarItem(icon: Icon(Icons.person), label: 'Profile'),
    ];

    return Scaffold(
      body: screens[_currentIndex],
      bottomNavigationBar: BottomNavigationBar(
        currentIndex: _currentIndex,
        onTap: (index) => setState(() => _currentIndex = index),
        items: navItems,
        selectedItemColor: AppColors.primaryRed,
        unselectedItemColor: AppColors.textMuted,
        type: BottomNavigationBarType.fixed, // Added to prevent icon shifting with 3+ items
      ),
    );
  }
}