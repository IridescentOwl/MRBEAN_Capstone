package com.example.mrbean_disaster_management

import org.mrbean.engine.MeshApplication

/**
 * The one mesh-engine owner in this process: the foreground service and the MethodChannel bridge
 * share its encrypted store.
 */
class MrbeanApplication : MeshApplication()
