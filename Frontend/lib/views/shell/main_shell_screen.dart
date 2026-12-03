import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

import '../../core/constants/app_colors.dart';
import '../../viewmodels/app_shell_viewmodel.dart';
import '../../viewmodels/mesh_viewmodel.dart';
import '../../viewmodels/rescue_viewmodel.dart';
import '../common/status_banners.dart';
import '../guide/guide_screen.dart';
import '../home/home_screen.dart';
import '../home/rescuer_home_screen.dart';
import '../map/map_screen.dart';
import '../profile/profile_screen.dart';

class MainShell extends StatefulWidget {
  const MainShell({super.key, required this.isRescuer});

  final bool isRescuer;

  @override
  State<MainShell> createState() => _MainShellState();
}

class _MainShellState extends State<MainShell> with WidgetsBindingObserver {
  late final MeshViewModel _mesh;
  late final RescueViewModel _rescue;

  @override
  void initState() {
    super.initState();
    _mesh = context.read<MeshViewModel>();
    _rescue = context.read<RescueViewModel>();
    WidgetsBinding.instance.addObserver(this);
    _mesh.addListener(_onMesh);
    // After the first frame: these notify listeners.
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted) return;
      context.read<AppShellViewModel>().selectTab(0);
      _mesh.startUp();
      // Cached rescuer data is dropped as soon as this account is not a rescuer.
      widget.isRescuer ? _rescue.activate() : _rescue.forget();
    });
  }

  void _onMesh() {
    if (widget.isRescuer) _rescue.onMeshRecords(_mesh.status.records, _mesh.status.rescuer);
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      _mesh.resume();
      if (widget.isRescuer) _rescue.activate();
    } else if (state == AppLifecycleState.paused) {
      // The engine keeps working in its own service; only the screen stops asking.
      _mesh.pause();
      _rescue.deactivate();
    }
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    _mesh.removeListener(_onMesh);
    _mesh.pause();
    _rescue.deactivate();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final bool isRescuer = widget.isRescuer;
    final bool isSurvivor = !widget.isRescuer;

    final List<Widget> screens = [
      if (isSurvivor) const HomeScreen(),
      if (isRescuer) const RescuerHomeScreen(),
      if (isSurvivor) const GuideScreen(),
      if (isRescuer) const RescuerMapScreen(),
      const ProfileScreen(),
    ];

    final List<BottomNavigationBarItem> navItems = [
      const BottomNavigationBarItem(icon: Icon(Icons.home), label: 'Home'),
      if (isSurvivor) const BottomNavigationBarItem(icon: Icon(Icons.menu_book), label: 'Guides'),
      if (isRescuer) const BottomNavigationBarItem(icon: Icon(Icons.map), label: 'Maps'),
      const BottomNavigationBarItem(icon: Icon(Icons.person), label: 'Profile'),
    ];

    final int index = context.select<AppShellViewModel, int>((m) => m.selectedTabIndex).clamp(0, screens.length - 1);
    final bool meshOff = context.select<MeshViewModel, bool>((m) => !m.status.running);
    final bool neighbour = context.select<MeshViewModel, bool>((m) => m.neighborSosAlert);
    final bool newSos = isRescuer && context.select<RescueViewModel, bool>((m) => m.unseenSos > 0);
    final bool hasBanner = meshOff || neighbour || newSos;
    // The original screens are not all safe-area aware (profile), so the shell keeps clear of the status bar.
    final bool fullBleed = isRescuer && index == 1;

    return Scaffold(
      backgroundColor: AppColors.background,
      body: Column(
        children: [
          if (hasBanner) SafeArea(bottom: false, child: StatusBanners(isRescuer: isRescuer)),
          Expanded(
            child: MediaQuery.removePadding(
              context: context,
              removeTop: hasBanner,
              child: fullBleed ? screens[index] : SafeArea(bottom: false, child: screens[index]),
            ),
          ),
        ],
      ),
      bottomNavigationBar: BottomNavigationBar(
        currentIndex: index,
        onTap: (i) => context.read<AppShellViewModel>().selectTab(i),
        items: navItems,
        selectedItemColor: AppColors.primaryRed,
        unselectedItemColor: AppColors.textMuted,
        type: BottomNavigationBarType.fixed, // Added to prevent icon shifting with 3+ items
      ),
    );
  }
}
