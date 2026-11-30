package com.example.mrbean_disaster_management

import org.mrbean.engine.MeshApplication

/**
 * The one mesh-engine owner in this process (engine change E6). The native service and the MethodChannel bridge
 * share its encrypted store. Declared as android:name in AndroidManifest.xml.
 */
class MrbeanApplication : MeshApplication()
