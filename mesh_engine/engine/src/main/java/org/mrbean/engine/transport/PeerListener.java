package org.mrbean.engine.transport;
public interface PeerListener { void confirmed(Peer peer); void message(Peer peer,byte[] message); void disconnected(Peer peer); }
