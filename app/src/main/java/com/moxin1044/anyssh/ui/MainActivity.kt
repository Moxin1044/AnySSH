package com.moxin1044.anyssh.ui

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.moxin1044.anyssh.R
import com.moxin1044.anyssh.databinding.ActivityMainBinding
import com.moxin1044.anyssh.ui.hosts.HostsFragment
import com.moxin1044.anyssh.ui.settings.SettingsFragment
import com.moxin1044.anyssh.ui.tunnels.TunnelsFragment

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val sys = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(sys.left, sys.top, sys.right, sys.bottom)
            insets
        }

        binding.bottomNav.setOnItemSelectedListener(BottomNavigationView.OnNavigationItemSelectedListener { item ->
            val frag: Fragment = when (item.itemId) {
                R.id.nav_hosts -> HostsFragment()
                R.id.nav_tunnels -> TunnelsFragment()
                R.id.nav_settings -> SettingsFragment()
                else -> return@OnNavigationItemSelectedListener false
            }
            supportFragmentManager.beginTransaction()
                .replace(R.id.nav_host_container, frag)
                .commit()
            true
        })

        if (savedInstanceState == null) {
            binding.bottomNav.selectedItemId = R.id.nav_hosts
        }
    }
}
