package com.lolaspeak.tutor.ui

import android.os.Bundle
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.MenuProvider
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.AppBarConfiguration
import androidx.navigation.ui.navigateUp
import androidx.navigation.ui.setupActionBarWithNavController
import androidx.navigation.ui.setupWithNavController
import com.lolaspeak.tutor.R
import com.lolaspeak.tutor.databinding.ActivityMainBinding
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private lateinit var navController: NavController
    private lateinit var appBarConfig: AppBarConfiguration

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)

        navController = (supportFragmentManager.findFragmentById(R.id.nav_host) as NavHostFragment).navController
        appBarConfig = AppBarConfiguration(setOf(R.id.topicsFragment, R.id.vocabularyFragment, R.id.grammarFragment,
            R.id.progressFragment, R.id.historyFragment, R.id.welcomeFragment))
        setupActionBarWithNavController(navController, appBarConfig)
        binding.bottomNav.setupWithNavController(navController)

        val noBottomBar = setOf(R.id.welcomeFragment, R.id.levelFragment, R.id.conversationFragment, R.id.settingsFragment)
        val noSettings = setOf(R.id.welcomeFragment, R.id.levelFragment, R.id.settingsFragment)
        addMenuProvider(object : MenuProvider {
            override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) = menuInflater.inflate(R.menu.main_toolbar, menu)
            override fun onPrepareMenu(menu: Menu) {
                menu.findItem(R.id.action_settings)?.isVisible = navController.currentDestination?.id !in noSettings
            }
            override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
                if (menuItem.itemId != R.id.action_settings) return false
                navController.navigate(R.id.action_global_settings)
                return true
            }
        })
        navController.addOnDestinationChangedListener { _, destination, _ ->
            binding.bottomNav.visibility = if (destination.id in noBottomBar) View.GONE else View.VISIBLE
            invalidateMenu()
        }
    }

    override fun onSupportNavigateUp(): Boolean = navController.navigateUp(appBarConfig) || super.onSupportNavigateUp()
}
